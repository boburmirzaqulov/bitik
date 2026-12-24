package uz.bitik.muharrir;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentCallbacks;
import android.content.ComponentName;
import android.content.UriPermission;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.util.Log;
import android.graphics.Insets;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.webkit.JavascriptInterface;
import android.webkit.MimeTypeMap;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net";
    private static final String BASE = "https://" + HOST + "/";
    private static final int REQ_PICK = 1, REQ_SAVE = 2, REQ_OPEN = 3;

    /** A file the web page may read through https://HOST/__file/<token>. */
    private static final class FileRef {
        final Uri uri; final String name; final String mime; final long size;
        FileRef(Uri u, String n, String m, long s) { uri = u; name = n; mime = m; size = s; }
    }

    private final Map<String, FileRef> files = new ConcurrentHashMap<>();
    private WebView web;
    private ValueCallback<Uri[]> pickCallback;
    private byte[] pendingBytes;
    private String pendingName;
    private String pendingIncoming;
    private boolean indexReady;
    /* the file this screen was opened for (OpenActivity); re-shown when returning from the editor */
    private String lastIncoming;

    /* Only the main screen reads this (file screens and finished activities return earlier), so it survives recreate(). */
    private static long lastRenderGone;
    private boolean webDead;
    private AlertDialog linkDialog;

    /* ---- the phone's font size (TextSizes, web/textsize.js, docs/large-text.md) ----
       textTold: the font size of the phone for which the page was last given its text sizes; 0 while no page has asked.
       Written on the bridge thread. textAsked: the font size for which the page has been told to ask again and has not
       answered yet. textWatch: see syncText. */
    private volatile float textTold;
    private float textAsked;
    private ComponentCallbacks textWatch;
    /* Tells the page to fetch its text sizes again and says what came of it: "none" (no page of ours there, or not yet),
       "same" or "changed", then the font size the page has now: the phone's and the one in use. BitikText cannot be an element
       of a document that happens to have this id: textsize.js sets it in the <head>, before the page has a body. */
    private static final String REFRESH_TEXT = "(function(){var t=window.BitikText;if(!t||typeof t.refresh!=='function')return 'none';"
            + "var c=t.refresh();return (c?'changed':'same')+' '+t.phone+' '+t.scale})()";

    /* ---- coming back after Android stopped the process in the background ----
       What is on screen goes into the saved instance state (memory held by the system, never a file of ours):
       Android hands it back only when it recreates this screen, not after the user swiped the app away or left it. */
    private static final String ST_URI = "bitik.open.uri", ST_PATH = "bitik.open.path", ST_EDITOR = "bitik.open.editor";
    /** A document to show again: the address of a file this screen registered itself (plus entry paths inside it), or the editor. */
    private static final class Shown {
        final String uri, path; final boolean editor;
        Shown(String u, String p, boolean e) { uri = u; path = p; editor = e; }
        String key() { return editor ? "editor" : uri + "\n" + path; }
    }
    private static final Shown EDITOR = new Shown(null, null, true);
    private volatile Shown shown;          // reported by the page (setOpenDoc), on the bridge thread
    private boolean onEditor;              // the editor page is loaded: it keeps its own draft
    private Shown pendingRestore;          // from the saved state: handed to the page once it is ready
    private Shown restoring;               // handed over, the page has not answered yet
    private boolean restoringEditor;
    /* Only the main screen reads this; static, so it survives recreate(). */
    private static String goneReopened;

    /** The app's pages and files live on https://HOST with the default port only. */
    private static boolean isAppOrigin(Uri u) {
        return u != null && "https".equalsIgnoreCase(u.getScheme()) && HOST.equalsIgnoreCase(u.getHost()) && u.getPort() == -1;
    }

    @Override
    protected void onDestroy() {
        try { if (linkDialog != null && linkDialog.isShowing()) linkDialog.dismiss(); } catch (Exception ignored) { /* window already gone */ }
        linkDialog = null;
        if (textWatch != null) { getApplicationContext().unregisterComponentCallbacks(textWatch); textWatch = null; }
        if (web != null && !webDead) {
            webDead = true;
            try { if (root != null) root.removeView(web); web.destroy(); } catch (Exception ignored) { /* teardown, best effort */ }
        }
        super.onDestroy();
    }

    /** Ask before a document link sends the user to another app; the address is shown in full. */
    private void confirmExternal(final Uri u) {
        if (isFinishing() || isDestroyed() || linkDialog != null && linkDialog.isShowing()) return;
        String shown = u.toString();
        if (shown.length() > 400) shown = shown.substring(0, 400) + "…";
        String host = u.getHost();
        linkDialog = new AlertDialog.Builder(this)
                .setTitle(I18n.t(this, "link_title"))
                .setMessage((host != null && !host.isEmpty() ? host + "\n\n" : "") + shown + "\n\n" + I18n.t(this, "link_note"))
                .setPositiveButton(I18n.t(this, "link_open"), (d, w) -> {
                    Intent i = new Intent(Intent.ACTION_VIEW, u).addCategory(Intent.CATEGORY_BROWSABLE);
                    try { startActivity(i); }
                    catch (Exception e) { Toast.makeText(MainActivity.this, I18n.t(MainActivity.this, "no_app"), Toast.LENGTH_LONG).show(); }
                })
                .setNegativeButton(I18n.t(this, "cancel"), null)
                .create();
        try { linkDialog.show(); } catch (Exception e) { linkDialog = null; }   // the window may already be gone
    }

    /** A file:// address inside the app's own data folder must never be opened on another app's request. */
    private boolean isPrivatePath(Uri uri) {
        if (!"file".equals(uri.getScheme())) return false;
        try {
            String p = uri.getPath();
            if (p == null) return true;
            String own = new File(getApplicationInfo().dataDir).getCanonicalPath();
            String c = new File(p).getCanonicalPath();
            return c.startsWith(own) || c.startsWith("/data/user/") || c.startsWith("/data/user_de/") || c.startsWith("/data/data/");
        } catch (IOException e) {
            return true;
        }
    }

    /** True in OpenActivity: the screen belongs to the app that sent the file. */
    protected boolean isExternalLaunch() {
        return false;
    }
    /* edge-to-edge (required on Android 15+): the page sits between two painted strips for the system bars */
    private FrameLayout root;
    private View statusBg, navBg;
    private boolean immersive;          // full screen reading: status and navigation bars hidden
    private int barTop = Color.parseColor("#E4E8E6"), barBottom = Color.parseColor("#F8F9F8");

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Journal.init(this);
        // recreated: the Word landscape toggle is not restored (the system keeps the requested orientation)
        if (state != null) setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        web = new WebView(this);
        root = new FrameLayout(this);
        statusBg = new View(this);
        navBg = new View(this);
        root.addView(web, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        root.addView(statusBg, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 0, Gravity.TOP));
        root.addView(navBg, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 0, Gravity.BOTTOM));
        setContentView(root);
        setupEdgeToEdge();
        setupBack();
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setTextZoom(100);          // on purpose: a text zoom would enlarge the documents too. The interface follows the phone by itself: TextSizes
        s.setSupportZoom(false);
        s.setMediaPlaybackRequiresUserGesture(true);

        web.addJavascriptInterface(new Bridge(), "BitikAndroid");
        // the application is told of every change of the phone's settings, this screen not always: see syncText
        textWatch = new ComponentCallbacks() {
            @Override public void onConfigurationChanged(Configuration c) { syncText("application", c); }
            @Override public void onLowMemory() { }
        };
        getApplicationContext().registerComponentCallbacks(textWatch);
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (pickCallback != null) pickCallback.onReceiveValue(null);
                pickCallback = callback;
                boolean image = false;
                for (String a : params.getAcceptTypes()) if (a != null && a.contains("image")) image = true;
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType(image ? "image/*" : "*/*");
                try {
                    startActivityForResult(i, REQ_PICK);
                } catch (ActivityNotFoundException e) {
                    pickCallback.onReceiveValue(null);
                    pickCallback = null;
                    return false;
                }
                return true;
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (!isAppOrigin(u)) return null;
                String path = u.getPath() == null ? "/" : u.getPath();
                if (path.startsWith("/__file/")) return serveFile(path.substring(8), req.getRequestHeaders());
                if (path.startsWith("/__thumb/")) return serveThumb(path.substring(9));
                return serveAsset(path);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                String sc = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
                if (isAppOrigin(u)) {
                    // inside the app only its three pages may be navigated to, and only in the main frame;
                    // an opened file (/__file/...) is data and is never shown as a page of the app
                    String p = u.getPath();
                    boolean page = "/".equals(p) || "/index.html".equals(p) || "/editor.html".equals(p) || "/licenses.html".equals(p);
                    return !(req.isForMainFrame() && page);
                }
                // Documents are untrusted: only web, mail and phone links may leave the app, and only after the
                // user has seen the address. intent:, file:, content: and every other scheme are dropped.
                if (req.isForMainFrame() && ("http".equals(sc) || "https".equals(sc) || "mailto".equals(sc) || "tel".equals(sc))) confirmExternal(u);
                return true;
            }

            @Override
            @TargetApi(26)   // Android calls this from API 26 on; older versions never reach it
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // A huge or hostile file can kill the WebView renderer; without this the whole app would crash.
                // Every WebView that shared the dead renderer gets this call, each in its own activity.
                if (view == web) webDead = true;
                // the page dies with its renderer and cannot report this itself; the journal knows what it showed
                if (view == web) Journal.note("renderer", detail != null && detail.didCrash() ? "renderer crashed" : "renderer killed by the system (memory)", null);
                try { if (root != null) root.removeView(view); view.destroy(); } catch (Exception ignored) { /* teardown, best effort */ }
                if (isFinishing() || isDestroyed()) return true;
                if (isExternalLaunch()) { toastRenderGone(); finish(); return true; }   // back to the app that sent the file
                long now = SystemClock.elapsedRealtime();
                boolean again = lastRenderGone != 0 && now - lastRenderGone < 15000;
                lastRenderGone = now;
                // the recreated screen shows the document again only if the system stopped the renderer (see reopenAfterGone)
                boolean reopen = !again && reopenAfterGone(detail);
                Log.i("Bitik", "renderer gone: crashed=" + (detail != null && detail.didCrash()) + " again=" + again + " reopen=" + reopen);
                if (!reopen) toastRenderGone();
                if (again) finish(); else recreate();                // a second crash in a row: do not loop
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
                indexReady = false;
                shown = null;                  // a new page shows no document until it reports one
                onEditor = isEditorUrl(url);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (restoringEditor && isEditorUrl(url)) { restoringEditor = false; restoring = null; leaveRestore(); }   // the draft is up
            }
        });

        web.loadUrl(BASE + "index.html");
        handleIntent(getIntent());
        Shown saved = readSaved(state);
        if (saved != null) {
            // Recreated after the process was stopped: the intent above is the old one again. What was on screen
            // is newer; in OpenActivity the intent's file stays the one the screen returns to after the editor.
            pendingRestore = saved;
            if (isExternalLaunch()) lastIncoming = pendingIncoming;
            pendingIncoming = null;
        }
    }

    /* ---------------- serving ---------------- */

    private static String mimeForPath(String p) {
        String e = p.substring(p.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        switch (e) {
            case "html": return "text/html";
            case "js": case "mjs": return "application/javascript";
            case "css": return "text/css";
            case "json": return "application/json";
            case "woff2": return "font/woff2";
            case "svg": return "image/svg+xml";
            case "png": return "image/png";
            case "wasm": return "application/wasm";
            default: return "application/octet-stream";
        }
    }

    private WebResourceResponse serveAsset(String path) {
        String p = path.equals("/") ? "index.html" : path.substring(1);
        try {
            InputStream in = getAssets().open(p);
            String mime = mimeForPath(p);
            String enc = mime.startsWith("text/") || mime.contains("javascript") || mime.contains("json") ? "UTF-8" : null;
            WebResourceResponse r = new WebResourceResponse(mime, enc, in);
            Map<String, String> h = new HashMap<>();
            h.put("Cache-Control", "no-cache");
            r.setResponseHeaders(h);
            return r;
        } catch (IOException e) {
            return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", new HashMap<>(), new ByteArrayInputStream(new byte[0]));
        }
    }

    private static final Pattern RANGE = Pattern.compile("bytes=(\\d*)-(\\d*)");

    private WebResourceResponse serveFile(String token, Map<String, String> reqHeaders) {
        FileRef f = files.get(token);
        Map<String, String> h = new HashMap<>();
        h.put("Accept-Ranges", "bytes");
        h.put("Cache-Control", "no-store");
        h.put("Content-Security-Policy", "sandbox");
        h.put("X-Content-Type-Options", "nosniff");
        if (f == null) return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", h, new ByteArrayInputStream(new byte[0]));
        try {
            InputStream in = getContentResolver().openInputStream(f.uri);
            if (in == null) throw new IOException("no stream");
            String range = null;
            if (reqHeaders != null) for (Map.Entry<String, String> e : reqHeaders.entrySet())
                if ("range".equalsIgnoreCase(e.getKey())) range = e.getValue();
            if (range != null && f.size > 0) {
                Matcher m = RANGE.matcher(range);
                if (m.matches()) {
                    long start, end;
                    if (m.group(1).isEmpty()) { start = Math.max(0, f.size - Long.parseLong(m.group(2))); end = f.size - 1; }
                    else { start = Long.parseLong(m.group(1)); end = m.group(2).isEmpty() ? f.size - 1 : Math.min(Long.parseLong(m.group(2)), f.size - 1); }
                    if (start > end || start >= f.size) {
                        in.close();
                        h.put("Content-Range", "bytes */" + f.size);
                        return new WebResourceResponse(f.mime, null, 416, "Range Not Satisfiable", h, new ByteArrayInputStream(new byte[0]));
                    }
                    boolean seeked = false;
                    if (in instanceof java.io.FileInputStream) {
                        try { ((java.io.FileInputStream) in).getChannel().position(start); seeked = true; } catch (Exception ignored) { /* skip() below */ }
                    }
                    if (!seeked) { long skipped = 0; while (skipped < start) { long k = in.skip(start - skipped); if (k <= 0) break; skipped += k; } }
                    long len = end - start + 1;
                    h.put("Content-Range", "bytes " + start + "-" + end + "/" + f.size);
                    h.put("Content-Length", String.valueOf(len));
                    return new WebResourceResponse(f.mime, null, 206, "Partial Content", h, new Limited(in, len));
                }
            }
            if (f.size > 0) h.put("Content-Length", String.valueOf(f.size));
            return new WebResourceResponse(f.mime, null, 200, "OK", h, in);
        } catch (Exception e) {
            Journal.log("serveFile", e);          // the page only sees a 404: the reason (permission gone, provider failed) is here
            return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", h, new ByteArrayInputStream(new byte[0]));
        }
    }

    private static final class Limited extends FilterInputStream {
        private long left;
        Limited(InputStream in, long n) { super(in); left = n; }
        @Override public int read() throws IOException { if (left <= 0) return -1; int b = super.read(); if (b >= 0) left--; return b; }
        @Override public int read(byte[] b, int off, int len) throws IOException {
            if (left <= 0) return -1;
            int n = super.read(b, off, (int) Math.min(len, left));
            if (n > 0) left -= n;
            return n;
        }
    }

    /* ---------------- home page pictures (web/thumbs.js) ----------------
       Covers of favourite documents and small pictures of recent photos, drawn by the page and kept here only to be
       shown again: files in getNoBackupFilesDir()/thumbs (never in a backup or a device-to-device transfer; app-private),
       each named by a random id the page chose (24 hex digits: nothing of the file's name), served at /__thumb/<id>.
       The page holds the index and decides what may exist; this side only checks what it is given. All disk work runs
       on one thread shared by every screen, so writes, deletes and listings happen in the order they were asked for. */
    private static final Pattern THUMB_ID = Pattern.compile("[0-9a-f]{24}");
    private static final int THUMB_MAX = 80 * 1024, THUMB_B64_MAX = (THUMB_MAX + 2) / 3 * 4 + 16, THUMB_FILES = 100;
    private static final ExecutorService THUMB_IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "bitik-thumbs"); t.setDaemon(true); return t;
    });

    private File thumbDir() {
        return new File(getNoBackupFilesDir(), "thumbs");
    }

    /** JPEG (FF D8 FF) or WebP (RIFF....WEBP): the only things kept or served. */
    private static boolean isThumbImage(byte[] b, int n) {
        if (n >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return true;
        return n >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
    }

    /** /__thumb/<id>: called on the WebView's own loader thread, so the small file is read right here. */
    private WebResourceResponse serveThumb(String id) {
        Map<String, String> h = new HashMap<>();
        h.put("Cache-Control", "no-store");
        h.put("X-Content-Type-Options", "nosniff");
        h.put("Content-Security-Policy", "sandbox");
        if (THUMB_ID.matcher(id).matches()) {
            File f = new File(thumbDir(), id);
            long len = f.length();
            if (len > 0 && len <= THUMB_MAX) {
                byte[] b = new byte[(int) len];
                int off = 0;
                try (InputStream in = new FileInputStream(f)) {
                    int k;
                    while (off < b.length && (k = in.read(b, off, b.length - off)) > 0) off += k;
                } catch (IOException ignored) { off = 0; /* deleted meanwhile: 404 */ }
                if (off == b.length && isThumbImage(b, off)) {
                    h.put("Content-Length", String.valueOf(b.length));
                    return new WebResourceResponse((b[0] & 0xFF) == 0xFF ? "image/jpeg" : "image/webp", null, 200, "OK", h, new ByteArrayInputStream(b));
                }
            }
        }
        return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", h, new ByteArrayInputStream(new byte[0]));
    }

    /** At most THUMB_FILES pictures (the page keeps fewer; this only bounds what a confused page could leave). */
    private static void trimThumbs(File dir) {
        File[] fs = dir.listFiles((d, n) -> THUMB_ID.matcher(n).matches());
        if (fs == null || fs.length <= THUMB_FILES) return;
        Arrays.sort(fs, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (int i = 0; i < fs.length - THUMB_FILES; i++) //noinspection ResultOfMethodCallIgnored
            fs[i].delete();
    }

    /* ---------------- file registry ---------------- */

    private String register(Uri uri) {
        String name = null; long size = -1;
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                if (!c.isNull(0)) name = c.getString(0);
                if (!c.isNull(1)) size = c.getLong(1);
            }
        } catch (Exception ignored) { /* provider without metadata */ }
        if (name == null) name = uri.getLastPathSegment();
        if (name == null) name = "Fayl";
        String mime = getContentResolver().getType(uri);
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
        if (mime == null || mime.equals("application/octet-stream")) {
            String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (m != null) mime = m;
        }
        if (mime == null) mime = "application/octet-stream";
        if (ext.isEmpty()) {
            String e = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
            if (e != null) name = name + "." + e;
        }
        if (size < 0) {
            try (android.content.res.AssetFileDescriptor afd = getContentResolver().openAssetFileDescriptor(uri, "r")) {
                if (afd != null) size = afd.getLength();
            } catch (Exception ignored) { /* size stays unknown */ }
        }
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        files.put(token, new FileRef(uri, name, mime, size));
        try {
            JSONObject o = new JSONObject();
            o.put("token", token);
            o.put("url", "/__file/" + token);
            o.put("name", name);
            o.put("mime", mime);
            o.put("size", size);
            o.put("uri", uri.toString());
            return o.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** Document URI of the folder containing a picked file; falls back to the file itself (the picker then opens near it). */
    private String folderOf(Uri uri) {
        try {
            if (DocumentsContract.isDocumentUri(this, uri) && "com.android.externalstorage.documents".equals(uri.getAuthority())) {
                String id = DocumentsContract.getDocumentId(uri);           // e.g. "primary:Download/Hujjatlar/buyruq.pdf"
                int slash = id.lastIndexOf('/'), colon = id.indexOf(':');
                String parent = slash > colon ? id.substring(0, slash) : (colon >= 0 ? id.substring(0, colon + 1) : null);
                if (parent != null) return DocumentsContract.buildDocumentUri(uri.getAuthority(), parent).toString();
            }
        } catch (Exception ignored) { /* the picker opens near the file */ }
        return uri.toString();
    }

    /* ---------------- favourites ---------------- */
    private static final long FAV_MAX = 300L * 1024 * 1024;

    private boolean isPersisted(Uri uri) {
        try {
            for (UriPermission p : getContentResolver().getPersistedUriPermissions())
                if (p.isReadPermission() && p.getUri().equals(uri)) return true;
        } catch (Exception ignored) { /* then a private copy is made */ }
        return false;
    }

    private static String safeName(String n) {
        String s = n == null ? "fayl" : n.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1f]", "_").trim();
        if (s.isEmpty() || s.equals(".") || s.equals("..")) s = "fayl";
        return s.length() > 120 ? s.substring(s.length() - 120) : s;
    }

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    /** Copies bytes into a new favourites folder; returns the provider URI, or null if too large / failed. */
    private Uri saveCopy(String name, InputStream in) throws IOException {
        String id = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        File dir = new File(FavProvider.root(this), id);
        if (!dir.mkdirs() && !dir.isDirectory()) throw new IOException("mkdir");
        String safe = safeName(name);
        File out = new File(dir, safe);
        long total = 0;
        try (OutputStream os = new FileOutputStream(out)) {
            byte[] buf = new byte[256 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > FAV_MAX) { os.close(); deleteTree(dir); return null; }
                os.write(buf, 0, n);
            }
        } catch (IOException e) {
            deleteTree(dir);
            throw e;
        }
        return FavProvider.uriFor(id, safe);
    }

    /** Can this URI still be opened? Uses a metadata query, so cloud files are not downloaded. */
    private boolean available(Uri uri) {
        if (FavProvider.AUTH.equals(uri.getAuthority())) {
            try { FavProvider.fileFor(this, uri); return true; } catch (Exception e) { return false; }
        }
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            return c != null && c.moveToFirst();
        } catch (Exception e) {
            return false;
        }
    }

    private void callback(String id, String json) {
        // a background answer may come after the screen or its renderer is gone
        runOnUiThread(() -> { if (!webDead && !isDestroyed()) web.evaluateJavascript("window.bitikCb && window.bitikCb(" + JSONObject.quote(id) + "," + JSONObject.quote(json) + ")", null); });
    }

    private boolean readable(Uri uri) {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            return in != null;
        } catch (Exception e) {
            return false;
        }
    }

    /* ---------------- incoming files ---------------- */

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        Uri uri = null;
        String action = intent.getAction();
        if (Intent.ACTION_VIEW.equals(action) || Intent.ACTION_EDIT.equals(action)) uri = intent.getData();
        else if (Intent.ACTION_SEND.equals(action)) {
            Parcelable p = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (p instanceof Uri) uri = (Uri) p;
        }
        if (uri == null || isPrivatePath(uri)) return;
        pendingRestore = null;                 // a file handed over now is newer than a saved one
        try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) { /* not every grant is persistable */ }
        pendingIncoming = register(uri);
        if (isExternalLaunch()) {
            try { JSONObject o = new JSONObject(pendingIncoming); o.put("external", true); pendingIncoming = o.toString(); } catch (Exception ignored) { /* register() failed: "" */ }
        }
        deliverIncoming();
    }

    private void deliverIncoming() {
        if (pendingIncoming == null) return;
        String url = web.getUrl();
        if (url != null && !url.contains("/index.html")) { web.loadUrl(BASE + "index.html"); return; }
        if (!indexReady) return;
        String json = pendingIncoming;
        pendingIncoming = null;
        if (isExternalLaunch()) lastIncoming = json;
        web.evaluateJavascript("window.bitikIncoming && window.bitikIncoming(" + JSONObject.quote(json) + ")", null);
    }

    /* ---------------- restoring after the process was stopped ---------------- */

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        Shown s = toSave();
        if (s == null) return;
        if (s.editor) out.putBoolean(ST_EDITOR, true);
        else { out.putString(ST_URI, s.uri); out.putString(ST_PATH, s.path); }
    }

    /** What to show again if the process is stopped now: a restore not yet done, else what is on screen. */
    private Shown toSave() {
        if (pendingRestore != null) return pendingRestore;
        if (restoring != null) return restoring;
        return onEditor ? EDITOR : shown;
    }

    private static Shown readSaved(Bundle b) {
        if (b == null) return null;
        if (b.getBoolean(ST_EDITOR, false)) return EDITOR;
        String u = b.getString(ST_URI);
        return u == null ? null : new Shown(u, b.getString(ST_PATH, "[]"), false);
    }

    private static boolean isEditorUrl(String url) {
        Uri u = url == null ? null : Uri.parse(url);
        return isAppOrigin(u) && "/editor.html".equals(u.getPath());
    }

    /** Entry paths inside an archive: at most 8 strings, 4 KB in all (the saved state must stay small). */
    private static String cleanPath(String json) {
        try {
            JSONArray a = new JSONArray(json == null ? "[]" : json), out = new JSONArray();
            if (a.length() > 8) return "[]";
            for (int i = 0; i < a.length(); i++) out.put(a.getString(i));
            String s = out.toString();
            return s.length() > 4096 ? "[]" : s;
        } catch (Exception e) {
            return "[]";
        }
    }

    /** Hands the saved document to the page. The page opens it through openUri, with the same checks as the recent list. */
    private void deliverRestore() {
        final Shown r = pendingRestore;
        pendingRestore = null;
        if (r == null) return;
        if (!enterRestore()) {             // start clean
            Log.i("Bitik", "restore: skipped, the last one never finished");
            Journal.note("restore", "skipped: the last restore never finished", null);
            restoreFailed(); return;
        }
        restoring = r;
        // set before the script runs: its answer may never arrive once the page has started to leave for the editor
        if (r.editor) restoringEditor = true;
        String json;
        try {
            JSONObject o = new JSONObject();
            if (r.editor) o.put("editor", true);
            else { o.put("uri", r.uri); o.put("path", new JSONArray(r.path)); if (isExternalLaunch()) o.put("external", true); }
            json = o.toString();
        } catch (Exception e) {
            json = "{}";
        }
        web.evaluateJavascript("window.bitikRestore ? window.bitikRestore(" + JSONObject.quote(json) + ") : 'gone'", v -> {
            if (restoring == r) restoring = null;
            Log.i("Bitik", "restore: " + v);                   // opened / editor / skip / gone (no file names in the log)
            if ("\"opened\"".equals(v)) return;                // restoreDone() lifts the guard once it is drawn
            if ("\"editor\"".equals(v)) { onEditor = true; return; }   // onPageFinished lifts the guard
            restoringEditor = false;
            leaveRestore();
            if (!"\"skip\"".equals(v)) restoreFailed();
        });
    }

    /** The saved document cannot be shown: the main screen stays on home; a file screen shows its intent's file again
     *  (as before this existed: the viewer then says if that file can no longer be read, and Back returns to the sender). */
    private void restoreFailed() {
        if (isExternalLaunch() && lastIncoming != null && pendingIncoming == null) { pendingIncoming = lastIncoming; deliverIncoming(); }
    }

    /* Crash-loop guard: a mark on disk (no file name or address) while a restored document is being drawn. If the app
       died meanwhile, the mark is still there next time: that restore is skipped and the mark cleared. */
    private static final String RESTORE_PREFS = "bitik.restore";

    private boolean enterRestore() {
        SharedPreferences p = getSharedPreferences(RESTORE_PREFS, MODE_PRIVATE);
        if (p.getBoolean("busy", false)) { p.edit().remove("busy").commit(); return false; }
        return p.edit().putBoolean("busy", true).commit();
    }

    private void leaveRestore() {
        getSharedPreferences(RESTORE_PREFS, MODE_PRIVATE).edit().remove("busy").apply();
    }

    private void toastRenderGone() {
        Toast.makeText(this, I18n.t(this, "render_gone"), Toast.LENGTH_LONG).show();
    }

    /** After the renderer was lost: should the recreated screen show the same document again? Only when the system
     *  stopped the renderer (memory), not when it crashed, and only once per document, so a file that keeps killing
     *  the renderer cannot loop. Otherwise nothing is saved and the home page comes back. */
    @TargetApi(26)   // only called from onRenderProcessGone
    private boolean reopenAfterGone(RenderProcessGoneDetail detail) {
        Shown s = toSave();
        boolean reopen = detail != null && !detail.didCrash() && s != null && !s.key().equals(goneReopened);
        goneReopened = reopen ? s.key() : null;
        if (!reopen) { pendingRestore = null; restoring = null; shown = null; onEditor = false; }
        return reopen;
    }

    /* ---------------- results ---------------- */

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (req == REQ_PICK) {
            if (pickCallback == null) return;
            Uri[] r = null;
            if (result == RESULT_OK && data != null && data.getData() != null) r = new Uri[]{data.getData()};
            pickCallback.onReceiveValue(r);
            pickCallback = null;
        } else if (req == REQ_OPEN) {
            if (result != RESULT_OK || data == null || data.getData() == null) return;
            Uri uri = data.getData();
            try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) { /* not every grant is persistable */ }
            String json = register(uri);
            /* remember where the file came from, so Back can return to that folder in the picker */
            try { JSONObject o = new JSONObject(json); o.put("fromPicker", true); o.put("pickerAt", folderOf(uri)); json = o.toString(); } catch (Exception ignored) { /* register() failed: "" */ }
            pendingRestore = null;             // the user's new choice is newer than a saved document
            if (indexReady) web.evaluateJavascript("window.bitikPicked && window.bitikPicked(" + JSONObject.quote(json) + ")", null);
            else pendingIncoming = json;       // the process was stopped while the picker was open: the page is still loading
        } else if (req == REQ_SAVE) {
            final String name = pendingName;
            final byte[] bytes = pendingBytes;
            pendingBytes = null;
            if (result != RESULT_OK || data == null || data.getData() == null || bytes == null) { notifySaved(false, name); return; }
            final Uri uri = data.getData();
            new Thread(() -> {
                boolean ok = false;
                try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    if (out != null) { out.write(bytes); ok = true; }
                } catch (Exception e) {          // some providers do not know "wt"
                    try (OutputStream out = getContentResolver().openOutputStream(uri, "w")) {
                        if (out != null) { out.write(bytes); ok = true; }
                    } catch (Exception e2) { Journal.log("saveFile.write", e2); }
                }
                final boolean fok = ok;
                runOnUiThread(() -> notifySaved(fok, name));
            }).start();
        }
    }

    private void notifySaved(boolean ok, String name) {
        web.evaluateJavascript("window.bitikSaved && window.bitikSaved(" + ok + "," + JSONObject.quote(name == null ? "" : name) + ")", null);
    }

    /* ---------------- chrome ---------------- */

    private static final String THEME_PREFS = "bitik";          // the same small settings file as the language (I18n)

    /** Dark bars and window: the user's choice in Settings (mirrored by the page through setTheme), else the phone's mode. */
    private boolean night() {
        String t = getSharedPreferences(THEME_PREFS, MODE_PRIVATE).getString("theme", "system");
        if ("dark".equals(t)) return true;
        if ("light".equals(t)) return false;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    @SuppressWarnings("deprecation")
    private void setupEdgeToEdge() {
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false);
        if (Build.VERSION.SDK_INT < 35) { w.setStatusBarColor(Color.TRANSPARENT); w.setNavigationBarColor(Color.TRANSPARENT); }
        if (Build.VERSION.SDK_INT >= 29) { w.setStatusBarContrastEnforced(false); w.setNavigationBarContrastEnforced(false); }
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(lp);
        }
        if (!night()) { barTop = Color.parseColor("#E4E8E6"); barBottom = Color.parseColor("#F8F9F8"); }
        else { barTop = Color.parseColor("#111816"); barBottom = Color.parseColor("#19211F"); }
        applyBarColors();
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int l, t, r, bt;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                Insets ime = insets.getInsets(WindowInsets.Type.ime());
                l = bars.left; t = bars.top; r = bars.right; bt = Math.max(bars.bottom, ime.bottom);
            } else {
                l = insets.getSystemWindowInsetLeft(); t = insets.getSystemWindowInsetTop();
                r = insets.getSystemWindowInsetRight(); bt = insets.getSystemWindowInsetBottom();
                if (Build.VERSION.SDK_INT >= 28 && insets.getDisplayCutout() != null) {
                    l = Math.max(l, insets.getDisplayCutout().getSafeInsetLeft());
                    r = Math.max(r, insets.getDisplayCutout().getSafeInsetRight());
                    t = Math.max(t, insets.getDisplayCutout().getSafeInsetTop());
                }
            }
            FrameLayout.LayoutParams wp = (FrameLayout.LayoutParams) web.getLayoutParams();
            if (wp.leftMargin != l || wp.topMargin != t || wp.rightMargin != r || wp.bottomMargin != bt) {
                wp.setMargins(l, t, r, bt); web.setLayoutParams(wp);
            }
            FrameLayout.LayoutParams sp = (FrameLayout.LayoutParams) statusBg.getLayoutParams();
            if (sp.height != t) { sp.height = t; statusBg.setLayoutParams(sp); }
            FrameLayout.LayoutParams np = (FrameLayout.LayoutParams) navBg.getLayoutParams();
            if (np.height != bt) { np.height = bt; navBg.setLayoutParams(np); }
            return Build.VERSION.SDK_INT >= 30 ? WindowInsets.CONSUMED : insets.consumeSystemWindowInsets();
        });
        root.requestApplyInsets();
    }

    @SuppressWarnings("deprecation")
    private void applyBarColors() {
        statusBg.setBackgroundColor(barTop);
        navBg.setBackgroundColor(barBottom);
        root.setBackgroundColor(barBottom);
        boolean lightTop = isLight(barTop), lightBottom = isLight(barBottom);
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                int val = (lightTop ? WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS : 0) | (lightBottom ? WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS : 0);
                c.setSystemBarsAppearance(val, mask);
            }
        } else {
            int f = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            // LAYOUT_STABLE would keep reporting the hidden bars' room, so it is left out while they are hidden
            if (immersive) f |= View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION;
            else f |= View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
            if (Build.VERSION.SDK_INT >= 23 && lightTop) f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26 && lightBottom) f |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            w.getDecorView().setSystemUiVisibility(f);
        }
    }

    /** Hide or show the status and navigation bars; while hidden, a swipe from the edge shows them for a moment. */
    private void applyImmersive() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c == null) return;
            if (immersive) {
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                c.hide(WindowInsets.Type.systemBars());
            } else {
                c.show(WindowInsets.Type.systemBars());
            }
        } else {
            applyBarColors();          // the bar flags live together with the colour flags there
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && immersive) applyImmersive();          // a dialog or another app may have brought the bars back
        if (hasFocus) syncText("focus", null);                // back from the phone's settings in a window over this one
    }

    /**
     * The page has the text sizes of one font size of the phone. When the phone has another one now, the page is told to
     * ask again: it is not loaded again, the open document stays where it is (web/textsize.js).
     *
     * Called wherever a change can show, because Android does not always say so. On the Android 7 emulator a screen
     * started at 130 % was never told that the phone went back to 100 % (CI). Read from Android 7.0's sources, the reason
     * is this: when it starts a screen, it notes the font size 1.0 for it whatever the phone is set to (the task's empty
     * settings are merged into the note in ActivityThread.performLaunchActivity, and "empty" has the font size 1.0 there).
     * A change to exactly 100 % is then no change, and onConfigurationChanged is not called: not while the screen is in
     * front, and not on the way back from the phone's settings. The screen's resources are right all the same, so they
     * are what is compared here; the application's own callback is called every time, and onResume and the window focus
     * are where a user comes back. A turn of the phone or the keyboard changes nothing here and writes nothing.
     *
     * why: who noticed; told: the settings that Android handed to a callback. Every log line is fixed words and numbers:
     * the emulator tests read them to say which step failed (tests/device).
     */
    private void syncText(String why, Configuration told) {
        if (web == null || webDead) return;
        float page = textTold;
        if (page == 0) return;                                 // no page has asked yet: it asks at its start
        float now = TextSizes.phone(this), app = TextSizes.phone(getApplicationContext());
        float said = told == null || told.fontScale <= 0 ? now : told.fontScale;
        if (now == page && app == page && said == page) return;
        boolean ask = now != page && now != textAsked;
        Log.i("Bitik", "font: " + why + ", screen " + now + ", application " + app + (told == null ? "" : ", told " + said) + ", page " + page
                + (ask ? ": asking the page" : now == page ? ": nothing new for this screen" : ": already asked"));
        if (!ask) return;
        textAsked = now;
        web.evaluateJavascript(REFRESH_TEXT, v -> {
            textAsked = 0;
            // the answer is the script's own, but it comes from a page that shows documents: only its known shape is written out
            boolean known = v != null && v.matches("\"(none|same|changed)( [0-9.]{1,8}){0,2}\"");
            Log.i("Bitik", "font: the page answered " + (known ? v.replace("\"", "") : "something else"));
        });
    }

    private static boolean isLight(int c) {
        return (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) > 150;
    }

    /* Back: Android 13+ delivers it through OnBackInvokedCallback (onBackPressed is no longer called when targeting 36) */
    private void setupBack() {
        if (Build.VERSION.SDK_INT >= 33) Back33.register(this, this::handleBack);   // why not here: see Back33
    }

    private void handleBack() {
        web.evaluateJavascript("window.bitikBack ? window.bitikBack() : false", value -> {
            if ("true".equals(value)) return;
            if (web.canGoBack()) web.goBack();
            else if (isExternalLaunch()) finish();
            else { pendingRestore = null; moveTaskToBack(true); }   // left with Back (even before the page was up): home next time
        });
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (!night()) { barTop = Color.parseColor("#E4E8E6"); barBottom = Color.parseColor("#F8F9F8"); }
        else { barTop = Color.parseColor("#111816"); barBottom = Color.parseColor("#19211F"); }
        applyBarColors();
        if (webDead) return;
        web.evaluateJavascript("window.bitikSyncBars && window.bitikSyncBars()", null);
        syncText("changed", c);          // the font size may be what changed
    }

    @Override
    protected void onResume() {
        super.onResume();
        // a file screen opened by another app may have changed the favourites or the recent list meanwhile
        if (web != null && !webDead && indexReady) web.evaluateJavascript("window.bitikResume && window.bitikResume()", null);
        syncText("resume", null);        // the font size may have been changed in the phone's settings meanwhile
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (web != null) web.evaluateJavascript("window.bitikFlush && window.bitikFlush()", null);
    }

    @Override
    @SuppressWarnings("deprecation")
    @SuppressLint("GestureBackNavigation")   // Android 12 and older; from 13 on setupBack() takes Back
    public void onBackPressed() {
        handleBack();
    }

    private Intent chooser(Intent target, String title) {
        Intent c = Intent.createChooser(target, title);
        c.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, new ComponentName[]{new ComponentName(this, MainActivity.class), new ComponentName(this, OpenActivity.class)});
        return c;
    }

    /* ---------------- bridge ---------------- */

    private class Bridge {
        @JavascriptInterface
        public void setBars(String top, String bottom) {
            runOnUiThread(() -> {
                try { barTop = Color.parseColor(top.trim()); barBottom = Color.parseColor(bottom.trim()); applyBarColors(); } catch (Exception e) { Journal.log("setBars", e); }
            });
        }

        @JavascriptInterface
        public void setLang(String code) {
            I18n.setLang(MainActivity.this, code);
        }

        /** "system" | "light" | "dark" (web/theme.js): known before the page loads, so a cold start has the right bars. */
        @JavascriptInterface
        public void setTheme(String mode) {
            String m = "light".equals(mode) || "dark".equals(mode) ? mode : "system";
            SharedPreferences p = getSharedPreferences(THEME_PREFS, MODE_PRIVATE);
            if (!m.equals(p.getString("theme", "system"))) p.edit().putString("theme", m).apply();
        }

        /** How large the phone makes these text sizes (web/textsize.js): asked at every page start, before the first paint,
         *  and again when the phone's font size changes. */
        @JavascriptInterface
        public String textSizes(String sp) {
            TextSizes.Answer a = TextSizes.answer(MainActivity.this, sp);
            if (!a.json.isEmpty()) textTold = a.phone;          // what syncText compares the phone with from now on
            return a.json;
        }

        /** Settings › "Ekran öçmasin": the page turns it on while a document is open and off when it closes. */
        @JavascriptInterface
        public void setKeepAwake(boolean on) {
            runOnUiThread(() -> {
                if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            });
        }

        @JavascriptInterface
        public void ready() {
            runOnUiThread(() -> {
                indexReady = true;
                if (pendingIncoming != null) pendingRestore = null;   // a file handed over is newer than a saved one
                if (pendingRestore != null) { deliverRestore(); return; }
                if (pendingIncoming == null && isExternalLaunch() && lastIncoming != null) pendingIncoming = lastIncoming;
                deliverIncoming();
            });
        }

        /** The page tells which document is on screen: the token of a file this screen handed out ("" for none) and,
         *  for a file inside an archive, the entry paths leading to it. The screen keeps its own address for the token,
         *  so the page cannot make it remember (and later open) any other file. */
        @JavascriptInterface
        public void setOpenDoc(String token, String path) {
            FileRef f = token == null || token.isEmpty() ? null : files.get(token);
            String u = f == null ? null : f.uri.toString();
            shown = u == null || u.length() > 4096 ? null : new Shown(u, cleanPath(path), false);
        }

        /** A restored document has been drawn without a crash: lift the crash-loop guard. */
        @JavascriptInterface
        public void restoreDone() {
            leaveRestore();
        }

        /** Closing the viewer in OpenActivity: go back to the app that sent the file. */
        @JavascriptInterface
        public void finishView() {
            if (isExternalLaunch()) runOnUiThread(MainActivity.this::finish);
        }

        /** A short tick, e.g. when a pinched file springs back to the screen width. It follows the phone's
         *  touch feedback setting, so no VIBRATE permission is needed. */
        @JavascriptInterface
        public void haptic() {
            runOnUiThread(() -> { if (web != null) web.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); });
        }

        /** Full screen reading: hide (true) or show (false) the status and navigation bars. */
        @JavascriptInterface
        public void setImmersive(boolean on) {
            runOnUiThread(() -> { immersive = on; applyImmersive(); });
        }

        /** Word: read with the screen turned sideways, also when auto-rotate is off; false gives the choice back. */
        @JavascriptInterface
        public void setLandscape(boolean on) {
            runOnUiThread(() -> setRequestedOrientation(on ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED));
        }

        @JavascriptInterface
        public void pickFile() {
            pickFileAt(null);
        }

        /** Opens the system file picker, starting in the given folder (Android 8+). */
        @JavascriptInterface
        public void pickFileAt(String at) {
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("*/*");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                if (at != null && !at.isEmpty() && Build.VERSION.SDK_INT >= 26) {
                    try { i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri.parse(at)); } catch (Exception ignored) { /* default folder */ }
                }
                try { startActivityForResult(i, REQ_OPEN); }
                catch (ActivityNotFoundException e) { Toast.makeText(MainActivity.this, I18n.t(MainActivity.this, "pick_none"), Toast.LENGTH_LONG).show(); }
            });
        }

        @JavascriptInterface
        public String openUri(String s) {
            try {
                Uri uri = Uri.parse(s);
                // the page may only reopen documents it was given (content:// with a grant), never raw paths
                if (!"content".equals(uri.getScheme()) || !readable(uri)) return "";
                return register(uri);
            } catch (Exception e) {
                return "";
            }
        }

        @JavascriptInterface
        public void share(String token) {
            final FileRef f = files.get(token);
            if (f == null) return;
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_SEND);
                i.setType(f.mime);
                i.putExtra(Intent.EXTRA_STREAM, f.uri);
                i.setClipData(ClipData.newRawUri(f.name, f.uri));
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try { startActivity(chooser(i, I18n.t(MainActivity.this, "share"))); } catch (Exception e) { Toast.makeText(MainActivity.this, I18n.t(MainActivity.this, "share_fail"), Toast.LENGTH_LONG).show(); }
            });
        }

        @JavascriptInterface
        public void openWith(String token) {
            final FileRef f = files.get(token);
            if (f == null) return;
            runOnUiThread(() -> {
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(f.uri, f.mime);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try { startActivity(chooser(i, I18n.t(MainActivity.this, "open_with"))); }
                catch (Exception e) { Toast.makeText(MainActivity.this, I18n.t(MainActivity.this, "no_app"), Toast.LENGTH_LONG).show(); }
            });
        }

        @JavascriptInterface
        public boolean playMedia(String token) {
            final FileRef f = files.get(token);
            if (f == null) return false;
            runOnUiThread(() -> {
                Intent i = new Intent(MainActivity.this, PlayerActivity.class);
                i.setData(f.uri);
                i.putExtra("title", f.name);
                i.putExtra("mime", f.mime);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(i);
            });
            return true;
        }

        /**
         * Adds an opened file to favourites. Files we hold a lasting permission for are kept as a
         * reference; files from temporary sources (Telegram, "open with" grants) are copied into the app.
         * Answers through window.bitikCb(cb, json): {uri,name,mime,size,copied} or {error}.
         */
        @JavascriptInterface
        public void favAdd(String token, String cb) {
            final FileRef f = files.get(token);
            if (f == null) { callback(cb, "{\"error\":\"gone\"}"); return; }
            new Thread(() -> {
                try {
                    JSONObject o = new JSONObject();
                    o.put("name", f.name); o.put("mime", f.mime); o.put("size", f.size);
                    boolean own = FavProvider.AUTH.equals(f.uri.getAuthority());
                    if (own || isPersisted(f.uri)) {
                        o.put("uri", f.uri.toString()); o.put("copied", own);
                    } else {
                        if (f.size > FAV_MAX) { callback(cb, "{\"error\":\"toobig\"}"); return; }
                        Uri copy;
                        try (InputStream in = getContentResolver().openInputStream(f.uri)) {
                            if (in == null) throw new IOException("no stream");
                            copy = saveCopy(f.name, in);
                        }
                        if (copy == null) { callback(cb, "{\"error\":\"toobig\"}"); return; }
                        o.put("uri", copy.toString()); o.put("copied", true);
                        o.put("size", FavProvider.fileFor(MainActivity.this, copy).length());
                    }
                    callback(cb, o.toString());
                } catch (Exception e) {
                    Journal.log("favAdd", e);
                    callback(cb, "{\"error\":\"fail\"}");
                }
            }).start();
        }

        /** Saves a file that exists only inside the page (extracted from an archive) as a favourite copy. */
        @JavascriptInterface
        public void favSaveBlob(String name, String mime, String b64, String cb) {
            new Thread(() -> {
                try {
                    byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
                    Uri copy = saveCopy(name, new ByteArrayInputStream(bytes));
                    if (copy == null) { callback(cb, "{\"error\":\"toobig\"}"); return; }
                    JSONObject o = new JSONObject();
                    o.put("uri", copy.toString()); o.put("name", name); o.put("mime", mime); o.put("size", bytes.length); o.put("copied", true);
                    callback(cb, o.toString());
                } catch (Exception e) {
                    Journal.log("favSaveBlob", e);
                    callback(cb, "{\"error\":\"fail\"}");
                }
            }).start();
        }

        /** Which favourites can still be opened: answers a JSON array of booleans. */
        @JavascriptInterface
        public void favCheck(String urisJson, String cb) {
            new Thread(() -> {
                JSONArray out = new JSONArray();
                try {
                    JSONArray in = new JSONArray(urisJson);
                    for (int i = 0; i < in.length(); i++) {
                        boolean ok;
                        try { ok = available(Uri.parse(in.getString(i))); } catch (Exception e) { ok = false; }
                        out.put(ok);
                    }
                } catch (Exception e) { Journal.log("favCheck", e); }
                callback(cb, out.toString());
            }).start();
        }

        /** Deletes the private copy of a removed favourite (references are left alone). */
        @JavascriptInterface
        public void favRemove(String uri) {
            try {
                Uri u = Uri.parse(uri);
                if (!FavProvider.AUTH.equals(u.getAuthority()) || u.getPathSegments().size() != 2) return;
                File dir = new File(FavProvider.root(MainActivity.this), u.getPathSegments().get(0));
                if (dir.getCanonicalPath().startsWith(FavProvider.root(MainActivity.this).getCanonicalPath() + File.separator)) deleteTree(dir);
            } catch (Exception ignored) { /* best-effort cleanup */ }
        }

        /** Deletes copies that no favourite refers to any more (e.g. after an undo window was cut short). */
        @JavascriptInterface
        public void favPrune(String keepJson) {
            try {
                java.util.HashSet<String> keep = new java.util.HashSet<>();
                JSONArray a = new JSONArray(keepJson);
                for (int i = 0; i < a.length(); i++) {
                    Uri u = Uri.parse(a.getString(i));
                    if (FavProvider.AUTH.equals(u.getAuthority()) && u.getPathSegments().size() == 2) keep.add(u.getPathSegments().get(0));
                }
                File[] dirs = FavProvider.root(MainActivity.this).listFiles();
                if (dirs != null) for (File d : dirs) if (!keep.contains(d.getName())) deleteTree(d);
            } catch (Exception ignored) { /* best-effort cleanup */ }
        }

        /** Keeps a picture the page made (web/thumbs.js) under its id. Answers {ok:true} or {error}. The input is
         *  checked as if hostile: the id's form, the length before decoding, then the bytes themselves. */
        @JavascriptInterface
        public void thumbPut(String id, String b64, String cb) {
            if (id == null || !THUMB_ID.matcher(id).matches() || b64 == null || b64.isEmpty() || b64.length() > THUMB_B64_MAX) { callback(cb, "{\"error\":\"bad\"}"); return; }
            final File dir = thumbDir();
            THUMB_IO.execute(() -> {
                String res;
                File tmp = new File(dir, id + ".tmp");
                try {
                    byte[] b = Base64.decode(b64, Base64.DEFAULT);
                    if (b.length == 0 || b.length > THUMB_MAX || !isThumbImage(b, b.length)) res = "{\"error\":\"type\"}";
                    else {
                        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("mkdir");
                        try (OutputStream os = new FileOutputStream(tmp)) { os.write(b); }
                        if (!tmp.renameTo(new File(dir, id))) throw new IOException("rename");
                        trimThumbs(dir);
                        Log.i("Bitik", "thumb: saved " + b.length + " B");          // a size only: the emulator tests look for it
                        res = "{\"ok\":true}";
                    }
                } catch (IllegalArgumentException e) {
                    res = "{\"error\":\"type\"}";                            // not base64
                } catch (Exception e) {
                    Journal.log("thumbPut", e);                              // e.g. storage full
                    res = "{\"error\":\"fail\"}";
                } finally {
                    //noinspection ResultOfMethodCallIgnored
                    tmp.delete();
                }
                callback(cb, res);
            });
        }

        /** Deletes the pictures with these ids (a JSON array; anything that is not an id is ignored). */
        @JavascriptInterface
        public void thumbDrop(String idsJson) {
            final ArrayList<String> ids = new ArrayList<>();
            try {
                JSONArray a = new JSONArray(idsJson);
                for (int i = 0; i < a.length() && i < 500; i++) { String s = a.optString(i, ""); if (THUMB_ID.matcher(s).matches()) ids.add(s); }
            } catch (Exception e) { return; }
            if (ids.isEmpty()) return;
            final File dir = thumbDir();
            THUMB_IO.execute(() -> {
                int n = 0;
                for (String s : ids) if (new File(dir, s).delete()) n++;
                if (n > 0) Log.i("Bitik", "thumb: dropped " + n);
            });
        }

        /** Deletes every picture (the setting was switched off). */
        @JavascriptInterface
        public void thumbClear() {
            final File dir = thumbDir();
            THUMB_IO.execute(() -> {
                File[] fs = dir.listFiles();
                deleteTree(dir);
                Log.i("Bitik", "thumb: cleared " + (fs == null ? 0 : fs.length));
            });
        }

        /** The pictures on disk as [[id, age in seconds], ...], so the page can mend its index after a crash or a
         *  half-done delete. A write that was cut short (.tmp) is removed here once it is a minute old. */
        @JavascriptInterface
        public void thumbList(String cb) {
            final File dir = thumbDir();
            THUMB_IO.execute(() -> {
                JSONArray out = new JSONArray();
                File[] fs = dir.listFiles();
                long now = System.currentTimeMillis();
                if (fs != null) for (File f : fs) {
                    long age = Math.max(0, (now - f.lastModified()) / 1000);
                    if (THUMB_ID.matcher(f.getName()).matches()) { if (out.length() < 1000) out.put(new JSONArray().put(f.getName()).put(age)); }
                    else if (age > 60) deleteTree(f);
                }
                callback(cb, out.toString());
            });
        }

        /* The native copy of the page's localStorage (web/mirror.js, MirrorHost.kt, :core:data). Each call only puts its
           work into a queue and returns; what fails there is in the journal and never reaches the page. */

        /** At every page start: all copied values, {key: text}. Which keys are copied: KEYS in web/mirror.js. */
        @JavascriptInterface
        public void mirrorSnapshot(String values) {
            MirrorHost.snapshot(MainActivity.this, values);
        }

        @JavascriptInterface
        public void mirrorSet(String key, String text) {
            MirrorHost.set(MainActivity.this, key, text);
        }

        @JavascriptInterface
        public void mirrorRemove(String key) {
            MirrorHost.remove(MainActivity.this, key);
        }

        /** Diagnostika: what the copy holds, in counts and fingerprints, once all calls before this one are written.
         *  Answers through window.bitikCb: {stores: {key: [records, fingerprint]}, snapshot: ms, failures: n} or {error}. */
        @JavascriptInterface
        public void mirrorState(String cb) {
            MirrorHost.state(MainActivity.this, json -> callback(cb, json));
        }

        @JavascriptInterface
        public void copy(String text) {
            runOnUiThread(() -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Bitik", text));
            });
        }

        /** Diagnostics sheet: what the page cannot know itself (app, Android, device, WebView, locale) and the
         *  Android journal, as JSON. Runs on the bridge thread, so reading the journal file is fine here. */
        @JavascriptInterface
        @SuppressWarnings("deprecation")
        public String diagInfo() {
            JSONObject o = new JSONObject();
            try {
                try {
                    PackageInfo p = getPackageManager().getPackageInfo(getPackageName(), 0);
                    o.put("app", p.versionName); o.put("code", Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode);
                } catch (Exception e) { Journal.log("diagInfo.app", e); }
                o.put("android", Build.VERSION.RELEASE); o.put("sdk", Build.VERSION.SDK_INT);
                o.put("maker", Build.MANUFACTURER); o.put("model", Build.MODEL);
                if (Build.VERSION.SDK_INT >= 26) {
                    PackageInfo w = WebView.getCurrentWebViewPackage();
                    if (w != null) { o.put("webview", w.packageName); o.put("webviewVersion", w.versionName); }
                }
                o.put("locale", Locale.getDefault().toLanguageTag());
                o.put("journal", Journal.entries());
            } catch (Exception e) { Journal.log("diagInfo", e); }
            return o.toString();
        }

        @JavascriptInterface
        public void diagClear() {
            Journal.clear();
        }

        /** What the viewer shows now (kind, extension, size bucket), for a renderer crash record. */
        @JavascriptInterface
        public void diagNote(String kind, String ext, String size) {
            Journal.setView(kind, ext, size);
        }

        @JavascriptInterface
        public void saveFile(String name, String mime, String b64) {
            final byte[] bytes = Base64.decode(b64, Base64.DEFAULT);
            runOnUiThread(() -> {
                pendingBytes = bytes;
                pendingName = name;
                Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType(mime);
                i.putExtra(Intent.EXTRA_TITLE, name);
                try { startActivityForResult(i, REQ_SAVE); }
                catch (ActivityNotFoundException e) {
                    pendingBytes = null;
                    Toast.makeText(MainActivity.this, I18n.t(MainActivity.this, "save_fail"), Toast.LENGTH_LONG).show();
                }
            });
        }
    }
}
