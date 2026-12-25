package uz.bitik.muharrir;

import android.annotation.TargetApi;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.util.Locale;

/** The WebView of a screen: how it is set up, what it may load and what it may not. */
final class WebHost {
    private static final String HOST = "appassets.androidplatform.net";
    static final String BASE = "https://" + HOST + "/";

    private final MainActivity screen;
    WebView web;
    boolean webDead;
    boolean indexReady;
    ValueCallback<Uri[]> pickCallback;

    WebHost(MainActivity screen) { this.screen = screen; }

    /** The app's pages and files live on https://HOST with the default port only. */
    private static boolean isAppOrigin(Uri u) {
        return u != null && "https".equalsIgnoreCase(u.getScheme()) && HOST.equalsIgnoreCase(u.getHost()) && u.getPort() == -1;
    }

    static boolean isEditorUrl(String url) {
        Uri u = url == null ? null : Uri.parse(url);
        return isAppOrigin(u) && "/editor.html".equals(u.getPath());
    }

    void start() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setTextZoom(100);          // on purpose: a text zoom would enlarge the documents too. The interface follows the phone by itself: TextSizes
        s.setSupportZoom(false);
        s.setMediaPlaybackRequiresUserGesture(true);

        web.addJavascriptInterface(new Bridge(screen), "BitikAndroid");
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
                    screen.startActivityForResult(i, MainActivity.REQ_PICK);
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
                if (path.startsWith("/__file/")) return screen.files.serveFile(path.substring(8), req.getRequestHeaders());
                if (path.startsWith("/__thumb/")) return screen.files.serveThumb(path.substring(9));
                return screen.files.serveAsset(path);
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
                if (req.isForMainFrame() && ("http".equals(sc) || "https".equals(sc) || "mailto".equals(sc) || "tel".equals(sc))) screen.confirmExternal(u);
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
                try { if (screen.root != null) screen.root.removeView(view); view.destroy(); } catch (Exception ignored) { /* teardown, best effort */ }
                if (screen.isFinishing() || screen.isDestroyed()) return true;
                if (screen.isExternalLaunch()) { screen.toastRenderGone(); screen.finish(); return true; }   // back to the app that sent the file
                long now = SystemClock.elapsedRealtime();
                boolean again = MainActivity.lastRenderGone != 0 && now - MainActivity.lastRenderGone < 15000;
                MainActivity.lastRenderGone = now;
                // the recreated screen shows the document again only if the system stopped the renderer (see reopenAfterGone)
                boolean reopen = !again && screen.reopenAfterGone(detail);
                Log.i("Bitik", "renderer gone: crashed=" + (detail != null && detail.didCrash()) + " again=" + again + " reopen=" + reopen);
                if (!reopen) screen.toastRenderGone();
                if (again) screen.finish(); else screen.recreate();                // a second crash in a row: do not loop
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
                indexReady = false;
                screen.shown = null;                  // a new page shows no document until it reports one
                screen.onEditor = isEditorUrl(url);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (screen.restoringEditor && isEditorUrl(url)) { screen.restoringEditor = false; screen.restoring = null; screen.leaveRestore(); }   // the draft is up
            }
        });
    }

    void callback(String id, String json) {
        // a background answer may come after the screen or its renderer is gone
        screen.runOnUiThread(() -> { if (!webDead && !screen.isDestroyed()) web.evaluateJavascript("window.bitikCb && window.bitikCb(" + JSONObject.quote(id) + "," + JSONObject.quote(json) + ")", null); });
    }
}
