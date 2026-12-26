package uz.bitik.muharrir;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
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
import android.os.Looper;
import android.os.Parcelable;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import android.util.Log;
import android.graphics.Insets;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;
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

    /* ---- the native home page (HomeLook, PhoneHome); null: the page's own is there, and none of this is used ---- */
    NativeHome home;
    final Front front = new Front(new Front.Stage() {
        @Override public void home() { showHome(); }
        @Override public void opening(boolean cover) { showOpening(cover); }
        @Override public void page() { showPage(); }
        @Override public void clear() { clearPage(); }
        @Override public void documents() { host.open("index.html"); }
    });
    private boolean isStarted, pageComes;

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
        if (home != null) home.close();
        host.stop();
        super.onDestroy();
    }

    /** Ask before a document link sends the user to another app; the address is shown in full. */
    boolean confirmExternal(final Uri u) {
        if (isFinishing() || isDestroyed() || linkDialog != null && linkDialog.isShowing()) return false;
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
                .setOnDismissListener(d -> homeInFront())
                .create();
        try { linkDialog.show(); return true; } catch (Exception e) { linkDialog = null; return false; }   // the window may already be gone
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
    private OrderRoom root;
    private View statusBg, navBg;
    boolean immersive;          // full screen reading: status and navigation bars hidden
    int barTop = Color.parseColor("#E4E8E6"), barBottom = Color.parseColor("#F8F9F8");

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Journal.init(this);
        // recreated: the Word landscape toggle is not restored (the system keeps the requested orientation)
        if (state != null) setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        files = new AppFiles(this);
        probe = getIntent() == null ? 0 : getIntent().getIntExtra("probe", 0);
        root = new OrderRoom(this);
        host = new WebHost(this, root);
        statusBg = new View(this);
        navBg = new View(this);
        root.addView(statusBg, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 0, Gravity.TOP));
        root.addView(navBg, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 0, Gravity.BOTTOM));
        setContentView(root);
        setupEdgeToEdge();
        setupBack();
        StoreHost.start(this);
        if (!isExternalLaunch() && HomeLook.of(this).startsNative()) startHome();
        if (home == null) {
            if (host.start()) { if (!isExternalLaunch()) StoreHost.languageIsNotAsked(this); }
            else if (!isExternalLaunch()) startHome();          // the old one was chosen, and there is no WebView for it now
            if (home == null && !host.isThere()) { sayNoPage(); finish(); return; }
        }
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
            if (home != null) askForRestored();
        }
    }

    /* PROBE, not to be merged. The launcher's screen: 1 the bars are made with the page, under the home page; 2 when the document is there. A file of another app: 3 the page's
       own bar, the native parts when the document is drawn; 4 those when ⋮ is tapped. 0: as it is. */
    int probe;
    private uz.bitik.home.ProbeBars bars;
    private WebRoom topRoom, bottomRoom;
    private View topView, bottomView;
    private int pl, pt, pr, pb;
    private boolean visual, best;
    private void note(String s) { Log.i("Bitik", "probe " + SystemClock.uptimeMillis() + " " + s); }

    private kotlin.Unit heard(String s) { note(s); return kotlin.Unit.INSTANCE; }
    private void probeBars() {
        if (topRoom != null) return;
        long t0 = SystemClock.uptimeMillis();
        if (bars == null) bars = new uz.bitik.home.ProbeBars(this, this::heard);
        topRoom = new WebRoom(this); bottomRoom = new WebRoom(this);
        topRoom.addView(topView = bars.top()); bottomRoom.addView(bottomView = bars.bottom());
        topRoom.setSeen(false); bottomRoom.setSeen(false);
        root.addView(topRoom, 1, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        root.addView(bottomRoom, 2, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        probePlace();
        root.getViewTreeObserver().addOnGlobalFocusChangeListener((was, now) -> note("focus " + where(now)));
        note("bars made in " + (SystemClock.uptimeMillis() - t0) + " ms");
    }
    private String where(View v) {
        for (View x = v; x != null; x = x.getParent() instanceof View ? (View) x.getParent() : null) if (x == topRoom) return "top"; else if (x == bottomRoom) return "bottom"; else if (home != null && x == home.getView()) return "home"; else if (x instanceof WebRoom) return "page";
        return v == null ? "nothing" : "other";
    }
    private void probeSeen(boolean on) { if (topRoom != null) { topRoom.setSeen(on); bottomRoom.setSeen(on); } }
    private void probePlace() {
        if (topRoom == null) return;
        FrameLayout.LayoutParams a = (FrameLayout.LayoutParams) topRoom.getLayoutParams(), b = (FrameLayout.LayoutParams) bottomRoom.getLayoutParams();
        a.setMargins(pl, pt, pr, 0); b.setMargins(pl, 0, pr, pb);
        topRoom.setLayoutParams(a); bottomRoom.setLayoutParams(b);
    }
    private void probeParts() {
        if (bars == null) bars = new uz.bitik.home.ProbeBars(this, this::heard);
        if (topView != null) return;
        long t0 = SystemClock.uptimeMillis();
        root.addView(topView = bars.parts(), 1, new FrameLayout.LayoutParams(1, 1));
        topView.getViewTreeObserver().addOnDrawListener(new ViewTreeObserver.OnDrawListener() { boolean told; @Override public void onDraw() { if (!told) { told = true; note("parts there after " + (SystemClock.uptimeMillis() - t0) + " ms"); } } });
    }
    private void barsGo(boolean gone) { topRoom.setVisibility(gone ? View.GONE : View.VISIBLE); bottomRoom.setVisibility(gone ? View.GONE : View.VISIBLE); note("bars " + (gone ? "go" : "come")); }

    void probeSays(String cmd) {
        if (cmd.equals("drawn")) { note("a page of the PDF is drawn"); if (probe == 3 && topView == null) host.whenDrawn(() -> Looper.myQueue().addIdleHandler(() -> { probeParts(); return false; })); return; }
        if (cmd.equals("menu")) { probeParts(); bars.menu(); return; }
        if (probe != 1 && probe != 2) return;
        if (bars == null) bars = new uz.bitik.home.ProbeBars(this, this::heard);
        String[] c = cmd.split(":", 2);
        switch (c[0]) {
            case "facts": try { JSONObject o = new JSONObject(c[1]); bars.facts(o.getString("name"), o.getString("meta")); } catch (Exception e) { note("bad facts"); } break;
            case "page": { String[] n = c[1].split("/"); bars.page(Integer.parseInt(n[0]), Integer.parseInt(n[1])); break; }
            case "strip": note("strip is " + c[1] + " px high"); break;
            case "full": { boolean on = c[1].equals("true"); if (best ? on : visual) host.whenDrawn(() -> barsGo(on)); else barsGo(on); break; }
            case "way": visual = c[1].equals("visual"); best = c[1].equals("best"); break;
            case "sample": probeSample(c[1], 5000); break;
            case "find": bars.find(c[1].equals("on")); break;
            case "word": note("word is " + bars.getText().length() + " long"); break;
            case "order": probeOrder(c[1]); break;
            default: note("what?");
        }
    }
    private void probeOrder(String how) {
        android.webkit.WebView web = host.probeWeb();
        if (web.getId() == View.NO_ID) { web.setId(View.generateViewId()); topView.setId(View.generateViewId()); bottomView.setId(View.generateViewId()); }
        View t = ((android.view.ViewGroup) topView).getChildAt(0), b = ((android.view.ViewGroup) bottomView).getChildAt(0);
        if (t.getId() == View.NO_ID) t.setId(View.generateViewId());
        if (b.getId() == View.NO_ID) b.setId(View.generateViewId());
        boolean bySelf = how.equals("bars"), byPage = how.equals("page");
        t.setAccessibilityTraversalBefore(bySelf ? web.getId() : View.NO_ID);
        b.setAccessibilityTraversalAfter(bySelf ? web.getId() : View.NO_ID);
        web.setAccessibilityTraversalAfter(byPage ? t.getId() : View.NO_ID);
        web.setAccessibilityTraversalBefore(byPage ? b.getId() : View.NO_ID);
        root.order = how.equals("room") ? new View[]{topRoom, (View) web.getParent(), bottomRoom} : null;
        root.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
        note("order " + how);
    }

    /** Picture after picture of a narrow column from the middle of the bar down into the page: what stands in the bar's place (the bar, the strip under it, which is red, or something
     *  else), and "page" with a new number whenever what is under the bar has changed. "#7 41ms bar page2": the seventh picture, 41 ms after the first. */
    @TargetApi(26)
    private void probeSample(String label, int ms) {
        final float dp = getResources().getDisplayMetrics().density;
        final int y = pt + Math.round(28 * dp), x = root.getWidth() * 3 / 4, high = Math.round(300 * dp), under = Math.round(34 * dp);
        final android.graphics.Rect at = new android.graphics.Rect(x, y, x + 4, y + high);
        final android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(4, high, android.graphics.Bitmap.Config.ARGB_8888);
        final int[] column = new int[high - under], n = {0, 0}, was = {0};
        final long t0 = SystemClock.uptimeMillis();
        final StringBuilder out = new StringBuilder();
        final android.os.Handler h = new android.os.Handler(Looper.getMainLooper());
        final String[] last = {""};
        new Runnable() {
            @Override public void run() {
                final Runnable me = this;
                android.view.PixelCopy.request(getWindow(), at, b, r -> {
                    long now = SystemClock.uptimeMillis() - t0; n[0]++;
                    String is;
                    if (r != 0) is = "error" + r;
                    else {
                        int c = b.getPixel(1, 1);
                        is = Color.red(c) > 200 && Color.green(c) < 60 && Color.blue(c) < 60 ? "RED" : Math.abs(Color.red(c) - Color.red(barTop)) + Math.abs(Color.green(c) - Color.green(barTop)) + Math.abs(Color.blue(c) - Color.blue(barTop)) <= 3 ? "bar" : "other";
                        b.getPixels(column, 0, 1, 1, under, 1, high - under);
                        int hash = java.util.Arrays.hashCode(column);
                        if (hash != was[0]) { was[0] = hash; n[1]++; }
                        is += " page" + n[1];
                    }
                    if (!is.equals(last[0])) { out.append(" #").append(n[0]).append(' ').append(now).append("ms ").append(is); last[0] = is; }
                    if (now < ms) h.post(me); else note("sample " + label + " from " + t0 + ":" + out + " | end #" + n[0] + " " + now + "ms");
                }, h);
            }
        }.run();
    }

    /* ---------------- a native home page over the WebView (Front says when) ---------------- */

    private void startHome() {
        HomeLook look = HomeLook.of(this);
        look.comesUp();
        home = PhoneHome.open(this);
        if (home == null) { look.works(); return; }          // the old one is there already
        Log.i("Bitik", "home: native");
        ActivityManager memory = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        if (memory != null && memory.isLowRamDevice()) warmUp.memoryIsShort();
        root.addView(home.getView(), 1, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        host.setSeen(false);
        applyBarColors();
        // the first thing to be seen, then the page: making a WebView takes long
        home.getView().getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                home.getView().getViewTreeObserver().removeOnPreDrawListener(this);
                root.post(MainActivity.this::pageWhenIdle);
                return true;
            }
        });
    }

    /** From Diagnostika of the one home page to the other. false: it is not to be had. */
    boolean changeHome(boolean old) {
        if (isExternalLaunch() || !HomeLook.of(this).choose(old)) { Toast.makeText(this, I18n.t(this, "home_fail"), Toast.LENGTH_LONG).show(); return false; }
        Log.i("Bitik", old ? "home: the old one is chosen" : "home: the new one is chosen");
        recreate();
        return true;
    }

    /** The page behind the home page gets ready for its first document: WarmUp says when. */
    private final WarmUp warmUp = new WarmUp(new WarmUp.Stage() {
        @Override public long now() { return SystemClock.uptimeMillis(); }
        @Override public void later(long ms) { root.postDelayed(warmUpIsDue, ms); }
        @Override public boolean isCalm() { return home != null && isStarted && !isDestroyed() && front.getAt() == Front.At.HOME && host.page.isReady(); }
        @Override public void warmUp() { host.page.tell("window.bitikWarmUp && window.bitikWarmUp()"); }
        @Override public void coolDown() { host.page.tell("window.bitikCoolDown && window.bitikCoolDown()"); }
    });
    private final Runnable warmUpIsDue = () -> MainActivity.this.warmUp.due();

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        warmUp.touched();
        return super.dispatchTouchEvent(e);
    }

    /** Makes the page before anybody needs it, when the app has nothing else to do. */
    void pageWhenIdle() {
        if (home == null || pageComes || host.isThere()) return;
        pageComes = true;
        Looper.myQueue().addIdleHandler(() -> {
            pageComes = false;
            if (isStarted && !isDestroyed() && !host.isThere() && home.wantsPage()) { host.start(); if (probe == 1) probeBars(); }
            return false;
        });
    }

    private void showHome() {
        Log.i("Bitik", "home: in front");
        home.opening(false, false);
        home.getView().setVisibility(View.VISIBLE);
        host.setSeen(false); probeSeen(false);
        applyBarColors();
        home.inFront();
        if (isStarted) { pageWhenIdle(); warmUp.wanted(); }
    }

    private void showOpening(boolean cover) {
        HomeLook.of(this).works();
        home.getView().setVisibility(View.VISIBLE);
        home.opening(true, cover); note("opening"); if (getIntent().getBooleanExtra("look", false)) probeSample("open", 5000);
        host.setSeen(true);          // under the home page: it is drawn, so that it can be there at once
        applyBarColors();
    }

    private void showPage() {
        host.setSeen(true); host.keepDrawing = probe == 5;
        if (probe == 1 || probe == 2) probeBars();
        note("asked for the page");
        host.whenDrawn(() -> {
            if (front.getAt() != Front.At.PAGE || home.getView().getVisibility() != View.VISIBLE) return;
            Log.i("Bitik", "home: behind the page");
            home.opening(false, false);
            home.getView().setVisibility(View.GONE); note("home is away");
            probeSeen(true);
            applyBarColors();
        });
    }

    /** Back was quicker than the page. */
    private void clearPage() {
        if (host.page.isReady()) host.page.tell("window.bitikHome && window.bitikHome()");
        else host.open("index.html");
    }

    private void homeInFront() {
        if (home != null && front.getAt() == Front.At.HOME) home.inFront();
    }

    private void askForRestored() {
        front.restore();
        orHome(host.isThere() || host.start());
    }

    /** Something was asked for that only the page can show, and there is no page to be had: the home page stays, and says so. Answers what it is given. */
    private boolean orHome(boolean hasPage) {
        if (hasPage) return true;
        host.page.setWaiting(null); pendingRestore = null;
        front.home();
        sayNoPage();
        return false;
    }

    private void sayNoPage() { Toast.makeText(this, I18n.t(this, "no_webview"), Toast.LENGTH_LONG).show(); }

    /** A file for the page, as AppFiles.register describes it. false: the native home page stays, there is no page to be had. */
    boolean showFile(String json) {
        pendingRestore = null;                 // newer than a saved one
        host.page.setWaiting(json);
        if (home != null) {
            home.openingLeft();                // and newer than one that is still being looked up
            front.document();
            if (!orHome(host.isThere() || host.start())) return false;
        }
        deliverIncoming();
        return true;
    }

    /** The editor or the licences, from the native pages. false: these stay, there is no page to be had. */
    boolean openOther(String page) {
        front.other();
        return orHome(host.open(page));
    }

    void documentIsShown() { front.shown(); }

    void homeIsWanted(String undo) {
        boolean closed = front.getAt() == Front.At.PAGE;
        front.closed();
        if (closed) home.removedInDocument(undo);
    }

    /** What the WebView, which is no longer there, had begun. The screen goes on; without a native home page it is made anew instead. */
    private void pageGone() {
        host.picked(null);
        if (restoring != null || restoringEditor) leaveRestore();
        restoring = null; restoringEditor = false;
        shown = null; onEditor = false;
        textTold = 0; textAsked = 0;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        if (immersive) { immersive = false; applyImmersive(); }
        host.page.abandon();
    }

    /** Android wants memory back while nobody sees the app. Only a page that shows nothing and has nothing left to do is given up; it says so itself. */
    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (home == null) return;
        warmUp.trimmed(level);
        if (level < TRIM_MEMORY_BACKGROUND || !mayGiveUpPage()) return;
        host.page.ask("window.bitikIdle ? window.bitikIdle() : false", v -> {
            if (!"true".equals(v) || !mayGiveUpPage()) return;
            host.stop();
            pageGone();
            Log.i("Bitik", "home: the page is given up");
        });
    }

    private boolean mayGiveUpPage() {
        return !isStarted && front.getAt() == Front.At.HOME && host.page.isReady() && host.page.getWaiting() == null && pendingRestore == null && restoring == null
                && !restoringEditor && !onEditor && pendingBytes == null && !host.isPicking();
    }

    /** From Diagnostika. A page that is not there yet hears of it when it is. */
    void clearPageJournal() {
        if (host.page.isReady()) host.page.tell(CLEAR_JOURNAL); else getSharedPreferences(StoreHost.PREFS, MODE_PRIVATE).edit().putBoolean("journal.cleared", true).apply();
    }
    private static final String CLEAR_JOURNAL = "window.BitikErr && window.BitikErr.clear()";
    private void clearedMeanwhile() {
        SharedPreferences p = getSharedPreferences(StoreHost.PREFS, MODE_PRIVATE);
        if (p.getBoolean("journal.cleared", false)) { p.edit().remove("journal.cleared").apply(); host.page.tell(CLEAR_JOURNAL); }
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
        try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) { /* not every grant is persistable */ }
        String json = files.register(uri);
        if (isExternalLaunch()) {
            try { JSONObject o = new JSONObject(json); o.put("external", true); json = o.toString(); } catch (Exception ignored) { /* register() failed: "" */ }
        }
        showFile(json);
    }

    private void deliverIncoming() {
        String json = host.page.deliver();
        if (json != null && isExternalLaunch()) lastIncoming = json;
    }

    /* ---------------- what WebHost and Bridge tell of the page ---------------- */

    void pageStarted(String url) {
        shown = null;                  // a new page shows no document until it reports one
        onEditor = WebHost.isEditorUrl(url);
        if (home != null) front.started(WebHost.isHomeUrl(url));
    }

    void pageFinished(String url) {
        if (restoringEditor && WebHost.isEditorUrl(url)) { restoringEditor = false; restoring = null; leaveRestore(); }   // the draft is up
    }

    void pageReady() {
        HomeLook.of(this).pageRuns();
        if (host.page.getWaiting() != null) pendingRestore = null;   // a file handed over is newer than a saved one
        if (home != null) { Log.i("Bitik", "home: the page is ready" + (front.getAt() == Front.At.OPENING && !front.getNeedsPage() ? ", a file is looked up" : "")); clearedMeanwhile(); }
        if (pendingRestore != null) { deliverRestore(); return; }
        if (home != null && host.page.getWaiting() == null) { front.nothingToShow(); warmUp.wanted(); return; }
        if (host.page.getWaiting() == null && isExternalLaunch() && lastIncoming != null) host.page.setWaiting(lastIncoming);
        deliverIncoming();
    }

    /** The WebView is gone with its renderer. */
    @TargetApi(26)   // Android reports this from API 26 on
    void rendererGone(RenderProcessGoneDetail detail) {
        if (isFinishing() || isDestroyed()) return;
        if (isExternalLaunch()) { toastRenderGone(); finish(); return; }   // back to the app that sent the file
        if (home != null) { rendererGoneUnderHome(detail); return; }
        long now = SystemClock.elapsedRealtime();
        boolean again = lastRenderGone != 0 && now - lastRenderGone < 15000;
        lastRenderGone = now;
        // the recreated screen shows the document again only if the system stopped the renderer (see reopenAfterGone)
        boolean reopen = !again && reopenAfterGone(detail);
        Log.i("Bitik", "renderer gone: crashed=" + (detail != null && detail.didCrash()) + " again=" + again + " reopen=" + reopen);
        if (!reopen) toastRenderGone();
        if (again) finish(); else recreate();                // a second crash in a row: do not loop
    }

    /** With a native home page the screen stays, and only a document that was there or on its way is worth a word. */
    @TargetApi(26)
    private void rendererGoneUnderHome(RenderProcessGoneDetail detail) {
        long now = SystemClock.elapsedRealtime();
        boolean again = lastRenderGone != 0 && now - lastRenderGone < 15000, wanted = front.getNeedsPage();
        lastRenderGone = now;
        Shown was = toSave();
        boolean reopen = wanted && !again && reopenAfterGone(detail);
        Log.i("Bitik", "renderer gone: crashed=" + (detail != null && detail.didCrash()) + " again=" + again + " reopen=" + reopen);
        pageGone();
        pendingRestore = reopen ? was : null;
        if (reopen) { askForRestored(); return; }
        host.page.setWaiting(null);
        if (wanted) toastRenderGone();
        if (wanted) front.home(); else if (isStarted && !again) pageWhenIdle();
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
            if ("\"editor\"".equals(v)) { if (restoringEditor) onEditor = true; return; }   // onPageFinished lifts the guard
            restoringEditor = false;
            leaveRestore();
            if (!"\"skip\"".equals(v)) restoreFailed();
        });
    }

    /** The saved document cannot be shown: the main screen stays on home; a file screen shows its intent's file again
     *  (as before this existed: the viewer then says if that file can no longer be read, and Back returns to the sender). */
    private void restoreFailed() {
        if (home != null) front.notRestored();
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
            if (home != null) showFile(json);
            else if (host.page.isReady()) host.page.tell("window.bitikPicked && window.bitikPicked(" + JSONObject.quote(json) + ")");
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
    boolean night() {
        String t = theme();
        if ("dark".equals(t)) return true;
        if ("light".equals(t)) return false;
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    String theme() { return getSharedPreferences(THEME_PREFS, MODE_PRIVATE).getString("theme", "system"); }

    /** From any thread. false: it was that already. */
    boolean keepTheme(String mode) {
        String m = "light".equals(mode) || "dark".equals(mode) ? mode : "system";
        if (m.equals(theme())) return false;
        getSharedPreferences(THEME_PREFS, MODE_PRIVATE).edit().putString("theme", m).apply();
        return true;
    }

    /** Chosen in the native Settings. The page, if there is one, hears of it from the store. */
    void themeChanged() {
        startColours();
        applyBarColors();
    }

    /** Until the page says what its own are. */
    private void startColours() {
        if (!night()) { barTop = Color.parseColor("#E4E8E6"); barBottom = Color.parseColor("#F8F9F8"); }
        else { barTop = Color.parseColor("#111816"); barBottom = Color.parseColor("#19211F"); }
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
        startColours();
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
            pl = l; pt = t; pr = r; pb = bt; probePlace();
            if (home != null) {
                FrameLayout.LayoutParams hp = (FrameLayout.LayoutParams) home.getView().getLayoutParams();
                if (hp.leftMargin != l || hp.topMargin != t || hp.rightMargin != r || hp.bottomMargin != bt) { hp.setMargins(l, t, r, bt); home.getView().setLayoutParams(hp); }
            }
            FrameLayout.LayoutParams sp = (FrameLayout.LayoutParams) statusBg.getLayoutParams();
            if (sp.height != t) { sp.height = t; statusBg.setLayoutParams(sp); }
            FrameLayout.LayoutParams np = (FrameLayout.LayoutParams) navBg.getLayoutParams();
            if (np.height != bt) { np.height = bt; navBg.setLayoutParams(np); }
            if (Build.VERSION.SDK_INT >= 30) return WindowInsets.CONSUMED;
            // Android 9 and 10 count the cutout apart from the bars: left in, the WebView gives it to the page as safe-area-inset-top,
            // and on a phone with a notch the room above the page is there twice
            WindowInsets rest = insets.consumeSystemWindowInsets();
            return Build.VERSION.SDK_INT >= 28 ? rest.consumeDisplayCutout() : rest;
        });
        root.requestApplyInsets();
    }

    @SuppressWarnings("deprecation")
    void applyBarColors() {
        int top = barTop, bottom = barBottom;
        if (home != null && home.getView().getVisibility() == View.VISIBLE) top = bottom = home.colour(night());          // the page's own are for when it is seen
        statusBg.setBackgroundColor(top);
        navBg.setBackgroundColor(bottom);
        root.setBackgroundColor(bottom);
        boolean lightTop = isLight(top), lightBottom = isLight(bottom);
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
        if (home != null) home.textSize(TextSizes.phone(this));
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

    /* Back: Android 13+ delivers it through OnBackInvokedCallback (onBackPressed is no longer called when targeting 36).
       It has one owner on every Android: handleBack. ComponentActivity has a dispatcher of its own, and what was registered there would be
       heard beside it from 13 on and never before that; so nothing of Bitik may register there (StartTest), and the native pages say what
       Back closes (NativeHome.back). A Compose dialog or menu is a window of its own and takes Back itself. */
    private void setupBack() {
        if (Build.VERSION.SDK_INT >= 33) Back33.register(this, this::handleBack);   // why not here: see Back33
    }

    private void handleBack() {
        if (home != null && front.getAt() != Front.At.PAGE) {
            if (front.getAt() == Front.At.OPENING) {
                if (!host.page.isReady()) Log.i("Bitik", "back: the page is not ready");
                host.page.setWaiting(null); pendingRestore = null;
                // left: neither shown again next time nor a reason to skip that
                if (restoring != null || restoringEditor) { restoring = null; restoringEditor = false; leaveRestore(); }
                home.openingLeft();
                front.home();
            } else if (!home.back()) moveTaskToBack(true);
            return;
        }
        if (!host.page.isReady() && !onEditor) Log.i("Bitik", "back: the home page is not ready");          // the emulator tests want to know that they were quick enough
        host.page.ask("window.bitikBack ? window.bitikBack() : false", value -> {
            if ("true".equals(value)) return;
            if (home != null) {          // the editor or the licences; without a page before them the home page is loaded for the next document
                if (front.getAt() != Front.At.PAGE || host.goBack()) return;
                front.home();
                if (host.isThere()) host.open("index.html");
                return;
            }
            if (host.goBack()) return;
            if (isExternalLaunch()) finish();
            else { pendingRestore = null; moveTaskToBack(true); }   // left with Back (even before the page was up): home next time
        });
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        startColours();
        applyBarColors();
        host.page.tell("window.bitikSyncBars && window.bitikSyncBars()");
        syncText("changed", c);          // the font size may be what changed
    }

    @Override
    protected void onResume() {
        super.onResume();
        // a file screen opened by another app may have changed the favourites or the recent list meanwhile
        if (host.page.isReady()) host.page.tell("window.bitikResume && window.bitikResume()");
        homeInFront();
        syncText("resume", null);        // the font size may have been changed in the phone's settings meanwhile
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (home != null) HomeLook.of(this).works();          // whoever has gone on from it has seen it
        host.page.tell("window.bitikFlush && window.bitikFlush()");
    }

    @Override
    protected void onStart() {
        super.onStart();
        isStarted = true;
        if (home != null) { home.started(); if (front.getAt() == Front.At.HOME && !home.getView().isLayoutRequested()) { pageWhenIdle(); warmUp.wanted(); } }
    }

    @Override
    protected void onStop() {
        super.onStop();
        isStarted = false;
        if (home != null) home.stopped();
        StoreHost.flush();
    }

    @Override
    @SuppressWarnings("deprecation")
    @SuppressLint({"GestureBackNavigation", "MissingSuperCall"})   // Android 12 and older; from 13 on setupBack() takes Back
    public void onBackPressed() {
        handleBack();
    }

    /** The phone's file chooser, starting in the given folder (Android 8+). false: there is none. */
    boolean pickFile(String at) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        if (at != null && !at.isEmpty() && Build.VERSION.SDK_INT >= 26) {
            try { i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri.parse(at)); } catch (Exception ignored) { /* default folder */ }
        }
        try { startActivityForResult(i, REQ_OPEN); return true; }
        catch (ActivityNotFoundException e) { Toast.makeText(this, I18n.t(this, "pick_none"), Toast.LENGTH_LONG).show(); return false; }
    }

    /** false: the clipboard did not take it. */
    boolean copy(String text) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm == null) return false;
            cm.setPrimaryClip(ClipData.newPlainText("Bitik", text));
            return true;
        } catch (Exception e) { Journal.log("copy", e); return false; }
    }

    Intent chooser(Intent target, String title) {
        Intent c = Intent.createChooser(target, title);
        c.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, new ComponentName[]{new ComponentName(this, MainActivity.class), new ComponentName(this, OpenActivity.class)});
        return c;
    }
}
