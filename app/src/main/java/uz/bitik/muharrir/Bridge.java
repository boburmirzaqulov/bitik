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
import android.view.HapticFeedbackConstants;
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
    Bridge(MainActivity screen) { this.screen = screen; }

    @JavascriptInterface
    public void setBars(String top, String bottom) {
        screen.runOnUiThread(() -> {
            try { screen.barTop = Color.parseColor(top.trim()); screen.barBottom = Color.parseColor(bottom.trim()); screen.applyBarColors(); } catch (Exception e) { Journal.log("setBars", e); }
        });
    }

    @JavascriptInterface
    public void setLang(String code) {
        I18n.setLang(screen, code);
    }

    /** "system" | "light" | "dark" (web/theme.js): known before the page loads, so a cold start has the right bars. */
    @JavascriptInterface
    public void setTheme(String mode) {
        String m = "light".equals(mode) || "dark".equals(mode) ? mode : "system";
        SharedPreferences p = screen.getSharedPreferences(MainActivity.THEME_PREFS, Context.MODE_PRIVATE);
        if (!m.equals(p.getString("theme", "system"))) p.edit().putString("theme", m).apply();
    }

    /** How large the phone makes these text sizes (web/textsize.js): asked at every page start, before the first paint,
     *  and again when the phone's font size changes. */
    @JavascriptInterface
    public String textSizes(String sp) {
        TextSizes.Answer a = TextSizes.answer(screen, sp);
        if (!a.json.isEmpty()) screen.textTold = a.phone;          // what syncText compares the phone with from now on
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
        screen.runOnUiThread(() -> {
            screen.host.indexReady = true;
            if (screen.pendingIncoming != null) screen.pendingRestore = null;   // a file handed over is newer than a saved one
            if (screen.pendingRestore != null) { screen.deliverRestore(); return; }
            if (screen.pendingIncoming == null && screen.isExternalLaunch() && screen.lastIncoming != null) screen.pendingIncoming = screen.lastIncoming;
            screen.deliverIncoming();
        });
    }

    /** The page tells which document is on screen: the token of a file this screen handed out ("" for none) and,
     *  for a file inside an archive, the entry paths leading to it. The screen keeps its own address for the token,
     *  so the page cannot make it remember (and later open) any other file. */
    @JavascriptInterface
    public void setOpenDoc(String token, String path) {
        AppFiles.FileRef f = token == null || token.isEmpty() ? null : screen.files.files.get(token);
        String u = f == null ? null : f.uri.toString();
        screen.shown = u == null || u.length() > 4096 ? null : new MainActivity.Shown(u, MainActivity.cleanPath(path), false);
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
        screen.runOnUiThread(() -> { if (screen.host.web != null) screen.host.web.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); });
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
        screen.runOnUiThread(() -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            if (at != null && !at.isEmpty() && Build.VERSION.SDK_INT >= 26) {
                try { i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri.parse(at)); } catch (Exception ignored) { /* default folder */ }
            }
            try { screen.startActivityForResult(i, MainActivity.REQ_OPEN); }
            catch (ActivityNotFoundException e) { Toast.makeText(screen, I18n.t(screen, "pick_none"), Toast.LENGTH_LONG).show(); }
        });
    }

    @JavascriptInterface
    public String openUri(String s) {
        try {
            Uri uri = Uri.parse(s);
            // the page may only reopen documents it was given (content:// with a grant), never raw paths
            if (!"content".equals(uri.getScheme()) || !screen.files.readable(uri)) return "";
            return screen.files.register(uri);
        } catch (Exception e) {
            return "";
        }
    }

    @JavascriptInterface
    public void share(String token) {
        final AppFiles.FileRef f = screen.files.files.get(token);
        if (f == null) return;
        screen.runOnUiThread(() -> {
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType(f.mime);
            i.putExtra(Intent.EXTRA_STREAM, f.uri);
            i.setClipData(ClipData.newRawUri(f.name, f.uri));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try { screen.startActivity(screen.chooser(i, I18n.t(screen, "share"))); } catch (Exception e) { Toast.makeText(screen, I18n.t(screen, "share_fail"), Toast.LENGTH_LONG).show(); }
        });
    }

    @JavascriptInterface
    public void openWith(String token) {
        final AppFiles.FileRef f = screen.files.files.get(token);
        if (f == null) return;
        screen.runOnUiThread(() -> {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(f.uri, f.mime);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try { screen.startActivity(screen.chooser(i, I18n.t(screen, "open_with"))); }
            catch (Exception e) { Toast.makeText(screen, I18n.t(screen, "no_app"), Toast.LENGTH_LONG).show(); }
        });
    }

    @JavascriptInterface
    public boolean playMedia(String token) {
        final AppFiles.FileRef f = screen.files.files.get(token);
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
     * Adds an opened file to favourites. Files we hold a lasting permission for are kept as a
     * reference; files from temporary sources (Telegram, "open with" grants) are copied into the app.
     * Answers through window.bitikCb(cb, json): {uri,name,mime,size,copied} or {error}.
     */
    @JavascriptInterface
    public void favAdd(String token, String cb) {
        final AppFiles.FileRef f = screen.files.files.get(token);
        if (f == null) { screen.host.callback(cb, "{\"error\":\"gone\"}"); return; }
        new Thread(() -> {
            try {
                JSONObject o = new JSONObject();
                o.put("name", f.name); o.put("mime", f.mime); o.put("size", f.size);
                boolean own = FavProvider.AUTH.equals(f.uri.getAuthority());
                if (own || screen.files.isPersisted(f.uri)) {
                    o.put("uri", f.uri.toString()); o.put("copied", own);
                } else {
                    if (f.size > AppFiles.FAV_MAX) { screen.host.callback(cb, "{\"error\":\"toobig\"}"); return; }
                    Uri copy;
                    try (InputStream in = screen.getContentResolver().openInputStream(f.uri)) {
                        if (in == null) throw new IOException("no stream");
                        copy = screen.files.saveCopy(f.name, in);
                    }
                    if (copy == null) { screen.host.callback(cb, "{\"error\":\"toobig\"}"); return; }
                    o.put("uri", copy.toString()); o.put("copied", true);
                    o.put("size", FavProvider.fileFor(screen, copy).length());
                }
                screen.host.callback(cb, o.toString());
            } catch (Exception e) {
                Journal.log("favAdd", e);
                screen.host.callback(cb, "{\"error\":\"fail\"}");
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
                if (copy == null) { screen.host.callback(cb, "{\"error\":\"toobig\"}"); return; }
                JSONObject o = new JSONObject();
                o.put("uri", copy.toString()); o.put("name", name); o.put("mime", mime); o.put("size", bytes.length); o.put("copied", true);
                screen.host.callback(cb, o.toString());
            } catch (Exception e) {
                Journal.log("favSaveBlob", e);
                screen.host.callback(cb, "{\"error\":\"fail\"}");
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
            screen.host.callback(cb, out.toString());
        }).start();
    }

    /** Deletes the private copy of a removed favourite (references are left alone). */
    @JavascriptInterface
    public void favRemove(String uri) {
        try {
            Uri u = Uri.parse(uri);
            if (!FavProvider.AUTH.equals(u.getAuthority()) || u.getPathSegments().size() != 2) return;
            File dir = new File(FavProvider.root(screen), u.getPathSegments().get(0));
            if (dir.getCanonicalPath().startsWith(FavProvider.root(screen).getCanonicalPath() + File.separator)) AppFiles.deleteTree(dir);
        } catch (Exception ignored) { /* best-effort cleanup */ }
    }

    /** Copies that no favourite refers to any more (e.g. after an undo window was cut short): set aside, not deleted (FavCopies.kt). */
    @JavascriptInterface
    public void favPrune(String keepJson) {
        MirrorHost.prune(screen, keepJson);
    }

    /** Keeps a picture the page made (web/thumbs.js) under its id. Answers {ok:true} or {error}. The input is
     *  checked as if hostile: the id's form, the length before decoding, then the bytes themselves. */
    @JavascriptInterface
    public void thumbPut(String id, String b64, String cb) {
        if (id == null || !AppFiles.THUMB_ID.matcher(id).matches() || b64 == null || b64.isEmpty() || b64.length() > AppFiles.THUMB_B64_MAX) { screen.host.callback(cb, "{\"error\":\"bad\"}"); return; }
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
            screen.host.callback(cb, res);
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
            screen.host.callback(cb, out.toString());
        });
    }

    /* The native copy of the page's localStorage (web/mirror.js, MirrorHost.kt, :core:data). Each call only puts its
       work into a queue and returns; what fails there is in the journal and never reaches the page. */

    /** At every page start: all copied values, {key: text}. Which keys are copied: KEYS in web/mirror.js. */
    @JavascriptInterface
    public void mirrorSnapshot(String values) {
        MirrorHost.snapshot(screen, values);
    }

    @JavascriptInterface
    public void mirrorSet(String key, String text) {
        MirrorHost.set(screen, key, text);
    }

    @JavascriptInterface
    public void mirrorRemove(String key) {
        MirrorHost.remove(screen, key);
    }

    /** Diagnostika: what the copy holds, in counts and fingerprints, once all calls before this one are written.
     *  Answers through window.bitikCb: {stores: {key: [records, fingerprint]}, snapshot: ms, failures: n} or {error}. */
    @JavascriptInterface
    public void mirrorState(String cb) {
        MirrorHost.state(screen, json -> screen.host.callback(cb, json));
    }

    @JavascriptInterface
    public void copy(String text) {
        screen.runOnUiThread(() -> {
            ClipboardManager cm = (ClipboardManager) screen.getSystemService(Context.CLIPBOARD_SERVICE);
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
                PackageInfo p = screen.getPackageManager().getPackageInfo(screen.getPackageName(), 0);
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
        screen.runOnUiThread(() -> {
            screen.pendingBytes = bytes;
            screen.pendingName = name;
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType(mime);
            i.putExtra(Intent.EXTRA_TITLE, name);
            try { screen.startActivityForResult(i, MainActivity.REQ_SAVE); }
            catch (ActivityNotFoundException e) {
                screen.pendingBytes = null;
                Toast.makeText(screen, I18n.t(screen, "save_fail"), Toast.LENGTH_LONG).show();
            }
        });
    }
}
