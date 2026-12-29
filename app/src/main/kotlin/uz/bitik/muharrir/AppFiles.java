package uz.bitik.muharrir;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.UriPermission;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;
import android.webkit.WebResourceResponse;

import org.json.JSONObject;

import uz.bitik.rules.NamesKt;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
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

/**
 * What the page of one screen may read: the app's own pages, the files that were handed to it (each under a token that only this screen
 * knows), the private copies of favourites and the small pictures of the home page. A Context only to reach them.
 */
final class AppFiles extends ContextWrapper {
    AppFiles(Context screen) { super(screen); }

    /** A file the web page may read through https://HOST/__file/<token>. */
    static final class FileRef {
        final Uri uri; final String name; final String mime; final long size;
        FileRef(Uri u, String n, String m, long s) { uri = u; name = n; mime = m; size = s; }
    }

    private final Map<String, FileRef> tokens = new ConcurrentHashMap<>();

    /** null: no such token. */
    FileRef get(String token) { return tokens.get(token); }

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

    WebResourceResponse serveAsset(String path) {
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

    WebResourceResponse serveFile(String token, Map<String, String> reqHeaders) {
        FileRef f = get(token);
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

    /* ---------------- pictures that only Android can read ---------------- */

    private final PhonePhotos photos = new PhonePhotos();

    /** The page shows the file with this token now, "" or null for none: what is being made for another one stops. */
    void photosOnlyFor(String token) { photos.keepOnly(token); }

    /** /__file/&lt;token&gt;/photo: a HEIC as a JPEG, for a page that could not read the file itself. Not the file: sharing, saving and other apps get that one.
     *  Called on a loader thread of the WebView's, of which each request has its own, so it may wait for the decoder here. 415: this phone cannot either. */
    WebResourceResponse servePhoto(String token) {
        FileRef f = get(token);
        Map<String, String> h = new HashMap<>();
        h.put("Cache-Control", "no-store");
        h.put("Content-Security-Policy", "sandbox");
        h.put("X-Content-Type-Options", "nosniff");
        try {
            if (f != null && Build.VERSION.SDK_INT >= 28 && isHeif(f.uri)) {
                PhonePhotos.Photo p = photos.open(token, isLeft -> HeicDecoder.decode(this, f.uri, isLeft));
                if (p != null) {
                    h.put("X-Photo-Size", p.width + "x" + p.height);          // of the original: the JPEG of a very large one has fewer pixels
                    return new WebResourceResponse("image/jpeg", null, 200, "OK", h, p.stream);
                }
            }
        } catch (Exception | OutOfMemoryError e) {
            Journal.log("photo", e);
        }
        return new WebResourceResponse("text/plain", "UTF-8", 415, "Unsupported Media Type", h, new ByteArrayInputStream(new byte[0]));
    }

    private boolean isHeif(Uri uri) throws IOException {
        byte[] head = new byte[256];
        int n = 0;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            int k;
            while (in != null && n < head.length && (k = in.read(head, n, head.length - n)) > 0) n += k;
        }
        return PhonePhotos.isHeif(head, n);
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
    static final Pattern THUMB_ID = Pattern.compile("[0-9a-f]{24}");
    static final int THUMB_MAX = 80 * 1024, THUMB_B64_MAX = (THUMB_MAX + 2) / 3 * 4 + 16, THUMB_FILES = 100;
    static final ExecutorService THUMB_IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "bitik-thumbs"); t.setDaemon(true); return t;
    });

    File thumbDir() {
        return new File(getNoBackupFilesDir(), "thumbs");
    }

    /** JPEG (FF D8 FF) or WebP (RIFF....WEBP): the only things kept or served. */
    static boolean isThumbImage(byte[] b, int n) {
        if (n >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return true;
        return n >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
    }

    /** /__thumb/<id>: called on the WebView's own loader thread, so the small file is read right here. */
    WebResourceResponse serveThumb(String id) {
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
    static void trimThumbs(File dir) {
        File[] fs = dir.listFiles((d, n) -> THUMB_ID.matcher(n).matches());
        if (fs == null || fs.length <= THUMB_FILES) return;
        Arrays.sort(fs, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (int i = 0; i < fs.length - THUMB_FILES; i++) //noinspection ResultOfMethodCallIgnored
            fs[i].delete();
    }

    /* ---------------- file registry ---------------- */

    /** What the phone says about a file. It may ask another app, and take its time. */
    FileRef describe(Uri uri) {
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
        name = NamesKt.limitedName(name);          // here, before anybody remembers it: the lists and the reading position know a file by its name
        if (size < 0) {
            try (android.content.res.AssetFileDescriptor afd = getContentResolver().openAssetFileDescriptor(uri, "r")) {
                if (afd != null) size = afd.getLength();
            } catch (Exception ignored) { /* size stays unknown */ }
        }
        return new FileRef(uri, name, mime, size);
    }

    /** From now on the page may read it; what the page is told of it, as JSON. */
    String register(Uri uri) {
        FileRef f = describe(uri);
        String token = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        tokens.put(token, f);
        try {
            JSONObject o = new JSONObject();
            o.put("token", token);
            o.put("url", "/__file/" + token);
            o.put("name", f.name);
            o.put("mime", f.mime);
            o.put("size", f.size);
            o.put("uri", uri.toString());
            return o.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** An address from the user's lists: only documents that Bitik was given (content:// with a grant), never raw paths. null: it cannot be opened (any more). */
    Uri reachable(String address) {
        try {
            Uri uri = Uri.parse(address);
            return "content".equals(uri.getScheme()) && readable(uri) ? uri : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** The same, registered; "": it cannot be opened. */
    String reopen(String address) {
        Uri uri = reachable(address);
        return uri == null ? "" : register(uri);
    }

    /** Document URI of the folder containing a picked file; falls back to the file itself (the picker then opens near it). */
    String folderOf(Uri uri) {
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
    static final long FAV_MAX = 300L * 1024 * 1024;

    boolean isPersisted(Uri uri) {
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

    static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    /** Copies bytes into a new favourites folder; returns the provider URI, or null if too large / failed. */
    Uri saveCopy(String name, InputStream in) throws IOException {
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

    /** Where a favourite's file is kept. */
    static final class Kept {
        final Uri uri; final long size; final boolean copied;
        Kept(Uri u, long s, boolean c) { uri = u; size = s; copied = c; }
    }

    /** For a favourite: files we hold a lasting permission for stay where they are, those from temporary sources (Telegram, "open with"
     *  grants) are copied into the app. null: too large for that. */
    Kept keep(FileRef f) throws IOException {
        boolean own = FavProvider.AUTH.equals(f.uri.getAuthority());
        if (own || isPersisted(f.uri)) return new Kept(f.uri, f.size, own);
        if (f.size > FAV_MAX) return null;
        try (InputStream in = getContentResolver().openInputStream(f.uri)) {
            if (in == null) throw new IOException("no stream");
            Uri copy = saveCopy(f.name, in);
            return copy == null ? null : new Kept(copy, FavProvider.fileFor(this, copy).length(), true);
        }
    }

    /** Can this URI still be opened? Uses a metadata query, so cloud files are not downloaded. */
    boolean available(Uri uri) {
        if (FavProvider.AUTH.equals(uri.getAuthority())) {
            try { FavProvider.fileFor(this, uri); return true; } catch (Exception e) { return false; }
        }
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            return c != null && c.moveToFirst();
        } catch (Exception e) {
            return false;
        }
    }

    boolean readable(Uri uri) {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            return in != null;
        } catch (Exception e) {
            return false;
        }
    }
}
