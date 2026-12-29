package uz.bitik.muharrir;

import android.annotation.TargetApi;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.Locale;

/**
 * The WebView of a screen: how it is set up, what it may load and what it may not. Nobody else touches it: it may not be there, and the
 * rest of the app speaks to the page through {@link PageQueue}.
 */
final class WebHost {
    private static final String HOST = "appassets.androidplatform.net";
    private static final String BASE = "https://" + HOST + "/";

    private final MainActivity screen;
    /** Where the WebView stands, below everything else on the screen, and its margins: they outlive the WebView. */
    private final WebRoom room;
    private final FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
    private WebView web;          // null: not made yet, or its renderer is gone
    private ValueCallback<Uri[]> pickCallback;
    /** The way to speak to the page, whether there is one or not. */
    final PageQueue page = new PageQueue(BASE + "index.html", json -> "window.bitikIncoming && window.bitikIncoming(" + JSONObject.quote(json) + ")");

    WebHost(MainActivity screen, FrameLayout root) {
        this.screen = screen;
        room = new WebRoom(screen);
        root.addView(room, 0, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    private static final class WebPage implements PageQueue.Page {
        private final WebView web;
        WebPage(WebView web) { this.web = web; }
        @Override public void run(String script, ValueCallback<String> answer) { web.evaluateJavascript(script, answer); }
        @Override public String url() { return web.getUrl(); }
        @Override public void load(String url) { web.loadUrl(url); }
    }

    /** The app's pages and files live on https://HOST with the default port only. */
    private static boolean isAppOrigin(Uri u) {
        return u != null && "https".equalsIgnoreCase(u.getScheme()) && HOST.equalsIgnoreCase(u.getHost()) && u.getPort() == -1;
    }

    static boolean isEditorUrl(String url) {
        Uri u = url == null ? null : Uri.parse(url);
        return isAppOrigin(u) && "/editor.html".equals(u.getPath());
    }

    static boolean isHomeUrl(String url) {
        Uri u = url == null ? null : Uri.parse(url);
        return isAppOrigin(u) && ("/index.html".equals(u.getPath()) || "/".equals(u.getPath()));
    }

    boolean isThere() { return web != null; }

    /** Makes the WebView and loads the home page. false: Android has no WebView, it is missing or just being updated. */
    boolean start() { return start("index.html"); }

    /** Shows one of the app's own pages, with a new WebView if there is none. false: as for {@link #start()}. */
    boolean open(String page) {
        if (web == null) return start(page);
        this.page.leave();
        web.loadUrl(BASE + page);
        return true;
    }

    private boolean start(String first) {
        // which exception it is depends on the version of Android; the next attempt looks for a WebView again
        try { web = new WebView(screen); }
        catch (RuntimeException | LinkageError e) { Journal.log("webview", e); Log.i("Bitik", "webview: there is none"); return false; }
        room.addView(web, 0, place);
        final PageQueue.Page mine = new WebPage(web);
        page.attach(mine);
        StoreHost.attach(page);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(true);
        s.setTextZoom(100);          // on purpose: a text zoom would enlarge the documents too. The interface follows the phone by itself: TextSizes
        s.setSupportZoom(false);
        s.setMediaPlaybackRequiresUserGesture(true);

        web.addJavascriptInterface(new Bridge(screen, mine), "BitikAndroid");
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
                AppFiles files = screen.files;
                return Route.serve(u.getPath(), new Route.Shelf<WebResourceResponse>() {
                    @Override public WebResourceResponse asset(String name) { return files.serveAsset(name); }
                    @Override public WebResourceResponse thumb(String id) { return files.serveThumb(id); }
                    @Override public WebResourceResponse file(String token) { return files.serveFile(token, req.getRequestHeaders()); }
                    @Override public WebResourceResponse photo(String token) { return files.servePhoto(token); }
                    @Override public WebResourceResponse missing() { return AppFiles.missing(new HashMap<>()); }
                });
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
                // the page dies with its renderer and cannot report this itself; the journal knows what it showed
                if (view == web) Journal.note("renderer", detail != null && detail.didCrash() ? "renderer crashed" : "renderer killed by the system (memory)", null);
                remove(view);
                screen.rendererGone(detail);
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
                page.started(mine);
                screen.files.photosOnlyFor("");
                screen.pageStarted(url);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                screen.pageFinished(url);
            }
        });
        web.loadUrl(BASE + first);
        if (screen.viewer != null) screen.viewer.comesUp();
        return true;
    }

    void stop() { if (web != null) remove(web); }

    /** With a native home page: is the page in front, or that? */
    void setSeen(boolean on) { room.setSeen(on); }

    /** Runs then when what the page shows now can be drawn, so that nobody sees what it showed before; but does not wait for ever. */
    void whenDrawn(Runnable then) {
        if (web == null) return;
        final boolean[] done = {false};
        final Runnable once = () -> { if (!done[0]) { done[0] = true; then.run(); } };
        web.postVisualStateCallback(0, new WebView.VisualStateCallback() { @Override public void onComplete(long id) { once.run(); } });
        room.postDelayed(once, 700);
    }

    /** The page has asked for a file, and the phone's chooser is open. */
    boolean isPicking() { return pickCallback != null; }

    private void remove(WebView view) {
        if (view == web) { web = null; screen.files.photosOnlyFor(""); page.detach(); StoreHost.detach(page); }
        try { room.removeView(view); view.destroy(); } catch (Exception ignored) { /* teardown, best effort */ }
    }

    void setMargins(int l, int t, int r, int b) {
        if (place.leftMargin == l && place.topMargin == t && place.rightMargin == r && place.bottomMargin == b) return;
        place.setMargins(l, t, r, b);
        if (web != null) web.setLayoutParams(place);
    }

    /** One page back, whichever it is. false: there is none. The page is asked to do it: WebView.goBack() and canGoBack() leave out a page that was not touched
     *  before it went on by itself, and a document whose native "Edit" was tapped is one: Back in the editor would lead past it. */
    boolean goBack() {
        if (web == null || web.copyBackForwardList().getCurrentIndex() < 1) return false;
        web.evaluateJavascript("history.back()", null);
        return true;
    }

    /** The keys go to the document: + and − for the zoom, Ctrl+F. */
    void focusPage() { if (web != null) web.requestFocus(); }

    /** The keyboard for the field in the page that has the focus there. */
    void typeInPage() {
        if (web == null) return;
        web.requestFocus();
        InputMethodManager m = (InputMethodManager) screen.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (m != null) m.showSoftInput(web, 0);
    }

    void haptic() { if (web != null) web.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); }

    /** The user's answer to the file chooser that the page asked for; null: none. */
    void picked(Uri[] files) {
        if (pickCallback == null) return;
        pickCallback.onReceiveValue(files);
        pickCallback = null;
    }

    /** From any thread. A background answer may come after the screen, its renderer or the page that asked is gone. */
    void answer(PageQueue.Page to, String id, String json) {
        screen.runOnUiThread(() -> page.answer(to, "window.bitikCb && window.bitikCb(" + JSONObject.quote(id) + "," + JSONObject.quote(json) + ")"));
    }
}
