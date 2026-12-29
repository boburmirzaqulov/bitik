package uz.bitik.muharrir;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.provider.DocumentsContract;
import android.util.Base64;
import android.util.Log;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Locale;

/** What a page can ask of the app: window.BitikAndroid. The methods are called by name from JavaScript, on a thread of the WebView's own. */
final class Bridge {
    private final MainActivity screen;
    private final PageQueue.Page page;
    /** For one page: what it asked for is answered to it and to no other. */
    Bridge(MainActivity screen, PageQueue.Page page) { this.screen = screen; this.page = page; }

    /** Answers through window.bitikCb, from any thread. */
    private void callback(String id, String json) { screen.host.answer(page, id, json); }

    @JavascriptInterface
    public void setBars(String top, String bottom) {
        screen.runOnUiThread(() -> {
            if (!screen.host.page.isCurrent(page)) return;
            try { screen.barTop = Color.parseColor(top.trim()); screen.barBottom = Color.parseColor(bottom.trim()); screen.applyBarColors(); } catch (Exception e) { Journal.log("setBars", e); }
        });
    }

    /** "system" | "light" | "dark" (web/theme.js): known before the page loads, so a cold start has the right bars. */
    @JavascriptInterface
    public void setTheme(String mode) {
        screen.keepTheme(mode);
    }

    /** How large the phone makes these text sizes (web/textsize.js): asked at every page start, before the first paint,
     *  and again when the phone's font size changes. */
    @JavascriptInterface
    public String textSizes(String sp) {
        TextSizes.Answer a = TextSizes.answer(screen, sp);
        if (!a.json.isEmpty() && screen.host.page.isCurrent(page)) screen.textTold = a.setting;          // what syncText compares with from now on
        return a.json;
    }

    /** Settings › "Ekran öçmasin": the page turns it on while a document is open and off when it closes. */
    @JavascriptInterface
    public void setKeepAwake(boolean on) {
        screen.runOnUiThread(() -> {
            if (on) screen.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else screen.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        });
    }

    @JavascriptInterface
    public void ready() {
        screen.runOnUiThread(() -> { if (screen.host.page.ready(page)) screen.pageReady(); });
    }

    /** Can this screen go over to the new home page? Not the one of another app's file, on which the page shows its own when the file cannot be read. */
    @JavascriptInterface
    public boolean hasNewHome() {
        return !screen.isExternalLaunch();
    }

    /** Diagnostika of the old home page: back to the new one, at once. */
    @JavascriptInterface
    public void newHome() {
        screen.runOnUiThread(() -> { if (screen.host.page.isCurrent(page)) screen.changeHome(false); });
    }

    /** Does this screen have a native home page (HomeLook)? Then the page has none: it shows a document or nothing. */
    @JavascriptInterface
    public boolean nativeHome() {
        return screen.home != null;
    }

    /** With a native home page: a document is on the page now. */
    @JavascriptInterface
    public void documentIsShown() {
        screen.order.say(() -> { if (screen.home != null && screen.host.page.isCurrent(page)) screen.documentIsShown(); });
    }

    /** With a native home page: the document is closed. undo: "", or the favourite that was just taken off in it, as
     *  {"r": its record, a JSON text, "i": its place in the list, "left": for how many ms "Qaytariş" is still offered}. */
    @JavascriptInterface
    public void homeIsWanted(String undo) {
        screen.order.say(() -> { if (screen.home != null && screen.host.page.isCurrent(page)) screen.homeIsWanted(undo); });          // in one row with viewerFacts
    }

    /* The native bars over a document (web/viewerbars.js, NativeViewer; docs/native-migration.md, "Xabarlar"). d: the number of the document that is meant. */

    /** Which of them does this screen have? "all", "parts" (only the menu, the windows and the toasts) or "": the page has its own. */
    @JavascriptInterface
    public String nativeViewer() {
        NativeViewer v = screen.viewer;
        return v == null ? "" : v.getMode();
    }

    /** Everything about the document that they show, each time. */
    @JavascriptInterface
    public void viewerFacts(long d, String json) { NativeViewer v = screen.viewer; if (v != null) v.facts(page, d, json); }

    /** moving: the counter is to be seen. */
    @JavascriptInterface
    public void viewerPage(long d, int no, boolean moving) { NativeViewer v = screen.viewer; if (v != null) v.page(page, d, no, moving); }

    @JavascriptInterface
    public void viewerFound(long d, int seq, String state, int at, int all) { NativeViewer v = screen.viewer; if (v != null) v.found(page, d, seq, state, at, all); }

    /** An empty place of the document was tapped, once. */
    @JavascriptInterface
    public void viewerTap(long d) { NativeViewer v = screen.viewer; if (v != null) v.tapped(page, d); }

    /** "find", "escape", "menu", "page". */
    @JavascriptInterface
    public void viewerKey(long d, String key) { NativeViewer v = screen.viewer; if (v != null) v.key(page, d, key); }

    /** A toast: a key of the dictionary and its values as JSON; action: "" or "undo". */
    @JavascriptInterface
    public void viewerSay(long no, String key, String vars, String action, int ms, boolean wide) { NativeViewer v = screen.viewer; if (v != null) v.say(page, no, key, vars, action, ms, wide); }

    /** The page tells which document is on screen: the token of a file this screen handed out ("" for none) and,
     *  for a file inside an archive, the entry paths leading to it. The screen keeps its own address for the token,
     *  so the page cannot make it remember (and later open) any other file. */
    @JavascriptInterface
    public void setOpenDoc(String token, String path) {
        if (!screen.host.page.isCurrent(page)) return;          // late, from a page that is no longer there
        AppFiles.FileRef f = token == null || token.isEmpty() ? null : screen.files.get(token);
        String u = f == null ? null : f.uri.toString();
        screen.shown = u == null || u.length() > 4096 ? null : new MainActivity.Shown(u, MainActivity.cleanPath(path), false);
        if (f != null) screen.runOnUiThread(() -> { if (screen.host.page.isCurrent(page)) screen.openDocIs(token); });
    }

    /** A restored document has been drawn without a crash: lift the crash-loop guard. */
    @JavascriptInterface
    public void restoreDone() {
        screen.leaveRestore();
    }

    /** Closing the viewer in OpenActivity: go back to the app that sent the file. */
    @JavascriptInterface
    public void finishView() {
        if (screen.isExternalLaunch()) screen.runOnUiThread(screen::finish);
    }

    /** A short tick, e.g. when a pinched file springs back to the screen width. It follows the phone's
     *  touch feedback setting, so no VIBRATE permission is needed. */
    @JavascriptInterface
    public void haptic() {
        screen.runOnUiThread(screen.host::haptic);
    }

    /** Full screen reading: hide (true) or show (false) the status and navigation bars. */
    @JavascriptInterface
    public void setImmersive(boolean on) {
        screen.runOnUiThread(() -> { screen.immersive = on; screen.applyImmersive(); });
    }

    /** Word: read with the screen turned sideways, also when auto-rotate is off; false gives the choice back. */
    @JavascriptInterface
    public void setLandscape(boolean on) {
        screen.runOnUiThread(() -> screen.setRequestedOrientation(on ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED));
    }

    @JavascriptInterface
    public void pickFile() {
        pickFileAt(null);
    }

    /** Opens the system file picker, starting in the given folder (Android 8+). */
    @JavascriptInterface
    public void pickFileAt(String at) {
        screen.runOnUiThread(() -> screen.pickFile(at));
    }

    @JavascriptInterface
    public String openUri(String s) {
        return screen.files.reopen(s);
    }

    @JavascriptInterface
    public void share(String token) {
        final AppFiles.FileRef f = screen.files.get(token);
        if (f == null) return;
        screen.runOnUiThread(() -> screen.share(f));
    }

    @JavascriptInterface
    public void openWith(String token) {
        final AppFiles.FileRef f = screen.files.get(token);
        if (f == null) return;
        screen.runOnUiThread(() -> screen.openWith(f));
    }

    @JavascriptInterface
    public boolean playMedia(String token) {
        final AppFiles.FileRef f = screen.files.get(token);
        if (f == null) return false;
        screen.runOnUiThread(() -> {
            Intent i = new Intent(screen, PlayerActivity.class);
            i.setData(f.uri);
            i.putExtra("title", f.name);
            i.putExtra("mime", f.mime);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            screen.startActivity(i);
        });
        return true;
    }

    /**
     * Adds an opened file to favourites (AppFiles.keep).
     * Answers through window.bitikCb(cb, json): {uri,name,mime,size,copied} or {error}.
     */
    @JavascriptInterface
    public void favAdd(String token, String cb) {
        final AppFiles.FileRef f = screen.files.get(token);
        if (f == null) { callback(cb, "{\"error\":\"gone\"}"); return; }
        new Thread(() -> {
            try {
                AppFiles.Kept k = screen.files.keep(f);
                if (k == null) { callback(cb, "{\"error\":\"toobig\"}"); return; }
                JSONObject o = new JSONObject();
                o.put("name", f.name); o.put("mime", f.mime); o.put("size", k.size); o.put("uri", k.uri.toString()); o.put("copied", k.copied);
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
                Uri copy = screen.files.saveCopy(name, new ByteArrayInputStream(bytes));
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
                    try { ok = screen.files.available(Uri.parse(in.getString(i))); } catch (Exception e) { ok = false; }
                    out.put(ok);
                }
            } catch (Exception e) { Journal.log("favCheck", e); }
            callback(cb, out.toString());
        }).start();
    }

    /** Deletes the private copy of a removed favourite, if no list needs it any more (references are left alone). */
    @JavascriptInterface
    public void favRemove(String uri) {
        StoreHost.removeCopy(screen, uri);
    }

    /** Keeps a picture the page made (web/thumbs.js) under its id. Answers {ok:true} or {error}. The input is
     *  checked as if hostile: the id's form, the length before decoding, then the bytes themselves. */
    @JavascriptInterface
    public void thumbPut(String id, String b64, String cb) {
        if (id == null || !AppFiles.THUMB_ID.matcher(id).matches() || b64 == null || b64.isEmpty() || b64.length() > AppFiles.THUMB_B64_MAX) { callback(cb, "{\"error\":\"bad\"}"); return; }
        final File dir = screen.files.thumbDir();
        AppFiles.THUMB_IO.execute(() -> {
            String res;
            File tmp = new File(dir, id + ".tmp");
            try {
                byte[] b = Base64.decode(b64, Base64.DEFAULT);
                if (b.length == 0 || b.length > AppFiles.THUMB_MAX || !AppFiles.isThumbImage(b, b.length)) res = "{\"error\":\"type\"}";
                else {
                    if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("mkdir");
                    try (OutputStream os = new FileOutputStream(tmp)) { os.write(b); }
                    if (!tmp.renameTo(new File(dir, id))) throw new IOException("rename");
                    AppFiles.trimThumbs(dir);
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
            for (int i = 0; i < a.length() && i < 500; i++) { String s = a.optString(i, ""); if (AppFiles.THUMB_ID.matcher(s).matches()) ids.add(s); }
        } catch (Exception e) { return; }
        if (ids.isEmpty()) return;
        final File dir = screen.files.thumbDir();
        AppFiles.THUMB_IO.execute(() -> {
            int n = 0;
            for (String s : ids) if (new File(dir, s).delete()) n++;
            if (n > 0) Log.i("Bitik", "thumb: dropped " + n);
        });
    }

    /** Deletes every picture (the setting was switched off). */
    @JavascriptInterface
    public void thumbClear() {
        final File dir = screen.files.thumbDir();
        AppFiles.THUMB_IO.execute(() -> {
            File[] fs = dir.listFiles();
            AppFiles.deleteTree(dir);
            Log.i("Bitik", "thumb: cleared " + (fs == null ? 0 : fs.length));
        });
    }

    /** The pictures on disk as [[id, age in seconds], ...], so the page can mend its index after a crash or a
     *  half-done delete. A write that was cut short (.tmp) is removed here once it is a minute old. */
    @JavascriptInterface
    public void thumbList(String cb) {
        final File dir = screen.files.thumbDir();
        AppFiles.THUMB_IO.execute(() -> {
            JSONArray out = new JSONArray();
            File[] fs = dir.listFiles();
            long now = System.currentTimeMillis();
            if (fs != null) for (File f : fs) {
                long age = Math.max(0, (now - f.lastModified()) / 1000);
                if (AppFiles.THUMB_ID.matcher(f.getName()).matches()) { if (out.length() < 1000) out.put(new JSONArray().put(f.getName()).put(age)); }
                else if (age > 60) AppFiles.deleteTree(f);
            }
            callback(cb, out.toString());
        });
    }

    /* The user's lists and settings (web/store.js, StoreHost.kt, PageStore in :core:data). The page waits for these answers; how long at most, PageStore says. */

    /** At every page start: what localStorage has, answered with what holds from now on and the language to start in. */
    @JavascriptInterface
    public String storeOpen(String said) {
        return StoreHost.open(screen, said);
    }

    /** The page had read old and wants text. */
    @JavascriptInterface
    public String storeSet(String key, String old, String text) {
        return StoreHost.set(screen, key, old, text == null ? "" : text);
    }

    @JavascriptInterface
    public String storeRemove(String key, String old) {
        return StoreHost.set(screen, key, old, null);
    }

    @JavascriptInterface
    public String storeGet(String key) {
        return StoreHost.get(screen, key);
    }

    /** Diagnostika: the store against its two files, in counts. Answers through window.bitikCb. */
    @JavascriptInterface
    public void storeState(String cb) {
        StoreHost.state(screen, json -> callback(cb, json));
    }

    @JavascriptInterface
    public void copy(String text) {
        screen.runOnUiThread(() -> screen.copy(text));
    }

    /** Diagnostics sheet: what the page cannot know itself (app, Android, device, WebView, locale) and the
     *  Android journal, as JSON. Runs on the bridge thread, so reading the journal file is fine here. */
    @JavascriptInterface
    public String diagInfo() {
        JSONObject o = new JSONObject();
        try {
            PhoneFacts f = new PhoneFacts(screen);
            if (f.version != null) { o.put("app", f.version); o.put("code", f.code); }
            o.put("android", f.android); o.put("sdk", f.sdk); o.put("maker", f.maker); o.put("model", f.model);
            if (f.webView != null) { o.put("webview", f.webView); o.put("webviewVersion", f.webViewVersion); }
            o.put("locale", f.locale);
            o.put("journal", Journal.entries());
        } catch (Exception e) { Journal.log("diagInfo", e); }
        return o.toString();
    }

    /** The page's own error journal, each time it changes (web/errlog.js): a native Diagnostika has no page to ask. */
    @JavascriptInterface
    public void diagKeep(String entries) {
        if (HomeLook.of(screen).isNative()) Journal.keepPage(entries);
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
        screen.runOnUiThread(() -> {
            // Two quick taps: one window is about to open already. A second one would have nothing to write for one of the two, and leave an empty file.
            if (screen.pendingBytes != null) { screen.notifySaved(false, name); return; }
            screen.pendingBytes = bytes;
            screen.pendingName = name;
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType(mime);
            i.putExtra(Intent.EXTRA_TITLE, name);
            try { screen.startActivityForResult(i, MainActivity.REQ_SAVE); }
            catch (ActivityNotFoundException e) {
                screen.pendingBytes = null;
                screen.notifySaved(false, name);          // the page waits for an answer to every save
                Toast.makeText(screen, I18n.t(screen, "save_fail"), Toast.LENGTH_LONG).show();
            }
        });
    }
}
