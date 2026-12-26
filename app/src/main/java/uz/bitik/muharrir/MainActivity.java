package uz.bitik.muharrir;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.AlertDialog;
import android.content.ComponentCallbacks;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.os.SystemClock;
import android.util.Log;
import android.graphics.Insets;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.webkit.RenderProcessGoneDetail;
import android.widget.Toast;

import androidx.activity.ComponentActivity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;

public class MainActivity extends ComponentActivity {
    static final int REQ_PICK = 1, REQ_SAVE = 2, REQ_OPEN = 3;

    AppFiles files;
    WebHost host;
    byte[] pendingBytes;
    String pendingName;
    /* the file this screen was opened for (OpenActivity); re-shown when returning from the editor */
    private String lastIncoming;

    /* Only the main screen reads this (file screens and finished activities return earlier), so it survives recreate(). */
    private static long lastRenderGone;
    private AlertDialog linkDialog;

    /* ---- the phone's font size (TextSizes, web/textsize.js, docs/large-text.md) ----
       textTold: the font size of the phone for which the page was last given its text sizes; 0 while no page has asked.
       Written on the bridge thread. textAsked: the font size for which the page has been told to ask again and has not
       answered yet. textWatch: see syncText. */
    volatile float textTold;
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
    static final class Shown {
        final String uri, path; final boolean editor;
        Shown(String u, String p, boolean e) { uri = u; path = p; editor = e; }
        String key() { return editor ? "editor" : uri + "\n" + path; }
    }
    private static final Shown EDITOR = new Shown(null, null, true);
    volatile Shown shown;          // reported by the page (setOpenDoc), on the bridge thread
    private boolean onEditor;              // the editor page is loaded: it keeps its own draft
    private Shown pendingRestore;          // from the saved state: handed to the page once it is ready
    private Shown restoring;               // handed over, the page has not answered yet
    private boolean restoringEditor;
    /* Only the main screen reads this; static, so it survives recreate(). */
    private static String goneReopened;

    @Override
    protected void onDestroy() {
        try { if (linkDialog != null && linkDialog.isShowing()) linkDialog.dismiss(); } catch (Exception ignored) { /* window already gone */ }
        linkDialog = null;
        if (textWatch != null) { getApplicationContext().unregisterComponentCallbacks(textWatch); textWatch = null; }
        host.stop();
        super.onDestroy();
    }

    /** Ask before a document link sends the user to another app; the address is shown in full. */
    void confirmExternal(final Uri u) {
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
    boolean immersive;          // full screen reading: status and navigation bars hidden
    int barTop = Color.parseColor("#E4E8E6"), barBottom = Color.parseColor("#F8F9F8");

    @Override
    protected void onCreate(Bundle state) {
        uz.bitik.data.StartTrace.variant = getIntent().getIntExtra("bitik.variant", 0);
        uz.bitik.data.StartTrace.processStart();
        uz.bitik.data.StartTrace.mark("create<");
        super.onCreate(state);
        uz.bitik.data.StartTrace.mark("create-super");
        Journal.init(this);
        // recreated: the Word landscape toggle is not restored (the system keeps the requested orientation)
        if (state != null) setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        files = new AppFiles(this);
        root = new FrameLayout(this);
        host = new WebHost(this, root);
        statusBg = new View(this);
        navBg = new View(this);
        root.addView(statusBg, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 0, Gravity.TOP));
        root.addView(navBg, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 0, Gravity.BOTTOM));
        setContentView(root);
        setupEdgeToEdge();
        setupBack();
        if (uz.bitik.data.StartTrace.getReadsEarly()) StoreHost.start(this);
        uz.bitik.data.StartTrace.mark("webview<");
        host.start();
        uz.bitik.data.StartTrace.mark("webview>");
        // the application is told of every change of the phone's settings, this screen not always: see syncText
        textWatch = new ComponentCallbacks() {
            @Override public void onConfigurationChanged(Configuration c) { syncText("application", c); }
            @Override public void onLowMemory() { }
        };
        getApplicationContext().registerComponentCallbacks(textWatch);
        handleIntent(getIntent());
        Shown saved = readSaved(state);
        if (saved != null) {
            // Recreated after the process was stopped: the intent above is the old one again. What was on screen
            // is newer; in OpenActivity the intent's file stays the one the screen returns to after the editor.
            pendingRestore = saved;
            if (isExternalLaunch()) lastIncoming = host.page.getWaiting();
            host.page.setWaiting(null);
        }
        uz.bitik.data.StartTrace.mark("create>");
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
        String json = files.register(uri);
        if (isExternalLaunch()) {
            try { JSONObject o = new JSONObject(json); o.put("external", true); json = o.toString(); } catch (Exception ignored) { /* register() failed: "" */ }
        }
        host.page.setWaiting(json);
        deliverIncoming();
    }

    private void deliverIncoming() {
        String json = host.page.deliver();
        if (json != null && isExternalLaunch()) lastIncoming = json;
    }

    /* ---------------- what WebHost and Bridge tell of the page ---------------- */

    void pageStarted(String url) {
        uz.bitik.data.StartTrace.mark("page-started");
        shown = null;                  // a new page shows no document until it reports one
        onEditor = WebHost.isEditorUrl(url);
    }

    void pageFinished(String url) {
        uz.bitik.data.StartTrace.mark("page-finished");
        if (restoringEditor && WebHost.isEditorUrl(url)) { restoringEditor = false; restoring = null; leaveRestore(); }   // the draft is up
    }

    void pageReady() {
        uz.bitik.data.StartTrace.mark("page-ready");
        if (host.page.getWaiting() != null) pendingRestore = null;   // a file handed over is newer than a saved one
        if (pendingRestore != null) { deliverRestore(); return; }
        if (host.page.getWaiting() == null && isExternalLaunch() && lastIncoming != null) host.page.setWaiting(lastIncoming);
        deliverIncoming();
    }

    /** The WebView is gone with its renderer. */
    @TargetApi(26)   // Android reports this from API 26 on
    void rendererGone(RenderProcessGoneDetail detail) {
        if (isFinishing() || isDestroyed()) return;
        if (isExternalLaunch()) { toastRenderGone(); finish(); return; }   // back to the app that sent the file
        long now = SystemClock.elapsedRealtime();
        boolean again = lastRenderGone != 0 && now - lastRenderGone < 15000;
        lastRenderGone = now;
        // the recreated screen shows the document again only if the system stopped the renderer (see reopenAfterGone)
        boolean reopen = !again && reopenAfterGone(detail);
        Log.i("Bitik", "renderer gone: crashed=" + (detail != null && detail.didCrash()) + " again=" + again + " reopen=" + reopen);
        if (!reopen) toastRenderGone();
        if (again) finish(); else recreate();                // a second crash in a row: do not loop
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

    /** Entry paths inside an archive: at most 8 strings, 4 KB in all (the saved state must stay small). */
    static String cleanPath(String json) {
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
        host.page.ask("window.bitikRestore ? window.bitikRestore(" + JSONObject.quote(json) + ") : 'gone'", v -> {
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
        if (isExternalLaunch() && lastIncoming != null && host.page.getWaiting() == null) { host.page.setWaiting(lastIncoming); deliverIncoming(); }
    }

    /* Crash-loop guard: a mark on disk (no file name or address) while a restored document is being drawn. If the app
       died meanwhile, the mark is still there next time: that restore is skipped and the mark cleared. */
    private static final String RESTORE_PREFS = "bitik.restore";

    private boolean enterRestore() {
        SharedPreferences p = getSharedPreferences(RESTORE_PREFS, MODE_PRIVATE);
        if (p.getBoolean("busy", false)) { p.edit().remove("busy").commit(); return false; }
        return p.edit().putBoolean("busy", true).commit();
    }

    void leaveRestore() {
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
            Uri[] r = null;
            if (result == RESULT_OK && data != null && data.getData() != null) r = new Uri[]{data.getData()};
            host.picked(r);
        } else if (req == REQ_OPEN) {
            if (result != RESULT_OK || data == null || data.getData() == null) return;
            Uri uri = data.getData();
            try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) { /* not every grant is persistable */ }
            String json = files.register(uri);
            /* remember where the file came from, so Back can return to that folder in the picker */
            try { JSONObject o = new JSONObject(json); o.put("fromPicker", true); o.put("pickerAt", files.folderOf(uri)); json = o.toString(); } catch (Exception ignored) { /* register() failed: "" */ }
            pendingRestore = null;             // the user's new choice is newer than a saved document
            if (host.page.isReady()) host.page.tell("window.bitikPicked && window.bitikPicked(" + JSONObject.quote(json) + ")");
            else host.page.setWaiting(json);       // the process was stopped while the picker was open: the page is still loading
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
        host.page.tell("window.bitikSaved && window.bitikSaved(" + ok + "," + JSONObject.quote(name == null ? "" : name) + ")");
    }

    /* ---------------- chrome ---------------- */

    static final String THEME_PREFS = "bitik";          // the same small settings file as the language (I18n)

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
            host.setMargins(l, t, r, bt);
            FrameLayout.LayoutParams sp = (FrameLayout.LayoutParams) statusBg.getLayoutParams();
            if (sp.height != t) { sp.height = t; statusBg.setLayoutParams(sp); }
            FrameLayout.LayoutParams np = (FrameLayout.LayoutParams) navBg.getLayoutParams();
            if (np.height != bt) { np.height = bt; navBg.setLayoutParams(np); }
            return Build.VERSION.SDK_INT >= 30 ? WindowInsets.CONSUMED : insets.consumeSystemWindowInsets();
        });
        root.requestApplyInsets();
    }

    @SuppressWarnings("deprecation")
    void applyBarColors() {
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
    void applyImmersive() {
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
        if (!host.page.isThere()) return;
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
        host.page.ask(REFRESH_TEXT, v -> {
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
        if (!host.page.isReady() && !onEditor) Log.i("Bitik", "back: the home page is not ready");          // the emulator tests want to know that they were quick enough
        host.page.ask("window.bitikBack ? window.bitikBack() : false", value -> {
            if ("true".equals(value)) return;
            if (host.goBack()) return;
            if (isExternalLaunch()) finish();
            else { pendingRestore = null; moveTaskToBack(true); }   // left with Back (even before the page was up): home next time
        });
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (!night()) { barTop = Color.parseColor("#E4E8E6"); barBottom = Color.parseColor("#F8F9F8"); }
        else { barTop = Color.parseColor("#111816"); barBottom = Color.parseColor("#19211F"); }
        applyBarColors();
        host.page.tell("window.bitikSyncBars && window.bitikSyncBars()");
        syncText("changed", c);          // the font size may be what changed
    }

    @Override
    protected void onResume() {
        super.onResume();
        // a file screen opened by another app may have changed the favourites or the recent list meanwhile
        if (host.page.isReady()) host.page.tell("window.bitikResume && window.bitikResume()");
        syncText("resume", null);        // the font size may have been changed in the phone's settings meanwhile
    }

    @Override
    protected void onPause() {
        super.onPause();
        host.page.tell("window.bitikFlush && window.bitikFlush()");
    }

    @Override
    protected void onStop() {
        super.onStop();
        StoreHost.flush();
    }

    @Override
    @SuppressWarnings("deprecation")
    @SuppressLint({"GestureBackNavigation", "MissingSuperCall"})   // Android 12 and older; from 13 on setupBack() takes Back
    public void onBackPressed() {
        handleBack();
    }

    Intent chooser(Intent target, String title) {
        Intent c = Intent.createChooser(target, title);
        c.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, new ComponentName[]{new ComponentName(this, MainActivity.class), new ComponentName(this, OpenActivity.class)});
        return c;
    }
}
