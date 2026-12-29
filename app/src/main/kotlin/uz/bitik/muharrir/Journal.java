package uz.bitik.muharrir;

import android.content.Context;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/**
 * The Android half of the error journal (web/errlog.js is the other): the last failures of the app, kept in a small
 * file in getFilesDir() so a user can hand them over from the "Diagnostika" sheet. Nothing is ever sent anywhere.
 * Privacy: exception class, scrubbed message (no URIs, paths, file names, quoted text) and stack frames of our own
 * package; never a file's name or content. Writes happen on a background thread, except for a crash, which is
 * written before the process dies. Nothing here may throw into the caller.
 */
final class Journal {
    private Journal() { }

    private static final String FILE = "errlog.json", PKG = "uz.bitik.";
    private static final int MAX = 30, MAX_BYTES = 24000, MAX_MSG = 300, MAX_FRAMES = 6, MAX_STACK = 1500;
    private static final String ELL = "\u2026";

    private static Context app;
    private static ArrayList<JSONObject> ring;                 // null until read from disk (on the journal thread)
    private static final ArrayList<JSONObject> pending = new ArrayList<>();
    private static boolean installed;
    private static volatile String view = "";                  // what the page shows: "pdf .pdf 10-100 MB"
    private static volatile String version = "";
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "bitik-journal"); t.setDaemon(true); return t;
    });

    /** Once per process: remembers where to write and records crashes before the system's handler runs. */
    static synchronized void init(Context c) {
        if (app == null) app = c.getApplicationContext();
        if (installed) return;
        installed = true;
        try { version = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (Exception e) { version = ""; }
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            boolean oldHome = false, webBars = false;          // on its own and first: whatever fails after it, the next start must not end like this one
            try { oldHome = HomeLook.processCrashed(e); } catch (Throwable ignored) { /* as below */ }
            try { webBars = ViewerLook.processCrashed(e); } catch (Throwable ignored) { /* as below */ }
            try {
                JSONObject o = entry(t == Looper.getMainLooper().getThread() ? "crash.main" : "crash.thread", "crash", e, view);
                synchronized (Journal.class) {          // synchronously: the process is about to die
                    load(); takePending(); merge(o);
                    if (oldHome) merge(entry("home", "event", null, "").put("m", "the native home page failed as it came up: the old one from the next start on"));
                    if (webBars) merge(entry("viewer", "event", null, "").put("m", "the native bars failed as they came up: the page's own from the next start on"));
                    save();
                }
            } catch (Throwable ignored) { /* the crash itself must still reach the system */ }
            if (prev != null) prev.uncaughtException(t, e);
            else { android.os.Process.killProcess(android.os.Process.myPid()); System.exit(10); }
        });
    }

    /** A failure that was caught and handled, but that we would want to know about. */
    static void log(String where, Throwable e) {
        try { queue(entry(where, "caught", e, view)); } catch (Throwable ignored) { /* never throws */ }
    }

    /** A failure without an exception (the renderer died, the player gave up). msg must hold no user data. */
    static void note(String where, String msg, String extra) {
        try {
            JSONObject o = entry(where, "event", null, extra == null ? view : extra);
            o.put("m", clip(scrub(msg), MAX_MSG));
            queue(o);
        } catch (Throwable ignored) { /* never throws */ }
    }

    private static final Pattern WORD = Pattern.compile("[a-z0-9]{0,12}");
    private static final String[] BUCKETS = {"", "<100 KB", "100 KB-1 MB", "1-10 MB", "10-100 MB", "100 MB-1 GB", ">1 GB"};

    /** What the page shows now (kind, extension, size bucket); anything else is dropped, so no name can get in. */
    static void setView(String kind, String ext, String size) {
        String k = kind == null ? "" : kind.toLowerCase(java.util.Locale.ROOT), x = ext == null ? "" : ext.toLowerCase(java.util.Locale.ROOT), s = "";
        if (!WORD.matcher(k).matches()) k = "";
        if (!WORD.matcher(x).matches()) x = "";
        for (String b : BUCKETS) if (b.equals(size)) s = b;
        StringBuilder v = new StringBuilder(k);
        if (!x.isEmpty()) v.append(v.length() > 0 ? " ." : ".").append(x);
        if (!s.isEmpty()) v.append(v.length() > 0 ? " " : "").append(s);
        view = v.toString();
    }

    /** The journal, oldest first (called off the main thread: it may read the file). */
    static synchronized JSONArray entries() {
        JSONArray a = new JSONArray();
        try { if (file() == null) return a; load(); takePending(); for (JSONObject o : ring) a.put(o); } catch (Throwable ignored) { /* an empty journal */ }
        return a;
    }

    static synchronized void clear() {
        synchronized (pending) { pending.clear(); }
        ring = new ArrayList<>();
        try { File f = file(); if (f != null) { //noinspection ResultOfMethodCallIgnored
            f.delete(); } } catch (Throwable ignored) { /* nothing to delete */ }
    }

    /* ---------------- the page's half, for a Diagnostika without a page ---------------- */

    private static final String PAGE_FILE = "errlog-page.json";
    /** A frame of our own scripts: a function, a file of the app, two numbers. scrub() would take the name of the file for a document's. */
    private static final Pattern PAGE_FRAME = Pattern.compile("at (?:[\\w.$<>\\[\\] ]{1,80} \\()?(?:[\\w-]{1,40}/){0,3}[\\w.-]{1,40}\\.(?:html|m?js)(?::\\d{1,7}){0,2}\\)?");

    /** The journal of the page as errlog.js has just written it, in place of the last copy. It is scrubbed there; what comes from a page is measured and scrubbed here again. */
    static synchronized void keepPage(String entries) {
        File f = pageFile();
        if (f == null || entries == null || entries.length() > 4 * MAX_BYTES) return;
        try {
            JSONArray in = new JSONArray(entries), out = new JSONArray();
            for (int i = Math.max(0, in.length() - MAX); i < in.length(); i++) {
                JSONObject o = in.optJSONObject(i), n = new JSONObject();
                if (o == null) continue;
                for (String k : new String[]{"t", "l", "n"}) if (o.opt(k) instanceof Number) n.put(k, o.getLong(k));
                for (String k : new String[]{"p", "w", "k", "x", "v", "e", "m"}) n.put(k, clip(scrub(o.optString(k)), MAX_MSG));
                StringBuilder s = new StringBuilder();
                for (String l : clip(o.optString("s"), MAX_STACK).split("\n")) if (!l.isEmpty()) s.append(s.length() > 0 ? "\n" : "").append(PAGE_FRAME.matcher(l).matches() ? l : scrub(l));
                n.put("s", s.toString());
                out.put(n);
            }
            if (out.length() == 0) { clearPage(); return; }
            File tmp = new File(f.getPath() + ".tmp");
            try (OutputStream os = new FileOutputStream(tmp)) { os.write(out.toString().getBytes(StandardCharsets.UTF_8)); }
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(f);
        } catch (Exception ignored) { /* the old copy stays */ }
    }

    static synchronized JSONArray pageEntries() {
        File f = pageFile();
        try { return f != null && f.isFile() ? new JSONArray(read(f)) : new JSONArray(); } catch (Exception e) { return new JSONArray(); }
    }

    static synchronized void clearPage() {
        File f = pageFile();
        if (f != null) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    private static File pageFile() { return app == null ? null : new File(app.getFilesDir(), PAGE_FILE); }

    /* ---------------- building an entry (on the caller's thread, no disk) ---------------- */

    private static JSONObject entry(String where, String kind, Throwable e, String extra) throws Exception {
        long now = System.currentTimeMillis();
        JSONObject o = new JSONObject();
        o.put("t", now); o.put("l", now); o.put("n", 1); o.put("p", "android"); o.put("k", kind);
        o.put("w", where == null ? "?" : where.replaceAll("[^\\w.:-]", ""));
        o.put("e", e == null ? "" : e.getClass().getName());
        o.put("m", e == null ? "" : clip(scrub(message(e)), MAX_MSG));
        o.put("s", e == null ? "" : stack(e));
        o.put("x", extra == null ? "" : extra);
        o.put("v", version);
        return o;
    }

    private static String message(Throwable e) {
        try { String m = e.getMessage(); return m == null ? "" : m; } catch (Throwable x) { return ""; }
    }

    /** A frame of our own code, in any of its modules. What the compiler adds carries our package name too, says nothing and would use up a line: the classes for
     *  calls to newer Android APIs, and those that only pass a lambda on. In the modules that R8 optimises a lambda's class holds the code itself; its
     *  frames name the map that decodes them (r8-map-id-..., docs/native-migration.md) and stay. */
    static boolean ours(StackTraceElement f) {
        String c = f.getClassName();
        return c.startsWith(PKG) && !"D8$$SyntheticClass".equals(f.getFileName()) && !c.contains("$$ExternalSyntheticApiModelOutline");
    }

    /** Frames of our own package (the system's own frames say little and are many); the first two if there are none. */
    private static String stack(Throwable e) {
        StringBuilder b = new StringBuilder();
        Throwable c = e;
        for (int depth = 0; c != null && depth < 3; depth++) {
            if (depth > 0) b.append("Caused by: ").append(c.getClass().getName()).append(": ").append(clip(scrub(message(c)), 160)).append('\n');
            StackTraceElement[] st = c.getStackTrace();
            int shown = 0;
            for (StackTraceElement f : st) if (ours(f) && shown < MAX_FRAMES) { b.append("at ").append(f).append('\n'); shown++; }
            if (shown == 0) for (int i = 0; i < Math.min(2, st.length); i++) b.append("at ").append(st[i]).append('\n');
            c = c.getCause() == c ? null : c.getCause();
        }
        return clip(b.toString().trim(), MAX_STACK);
    }

    private static final String DOC_EXT = "pdf|docx?|docm|dotx?|rtf|odt|xlsx?|xlsm|xlsb|ods|csv|tsv|pptx?|pptm|ppsx?|odp|txt|log|md|json|xml|html?|eml|msg|vcf"
            + "|jpe?g|png|gif|webp|bmp|heic|heif|avif|svg|tiff?|mp4|m4v|webm|mkv|3gp|mov|avi|mp3|m4a|aac|wav|ogg|opus|flac|amr|zip|rar|7z|tar|gz|tgz|apk|xps";
    private static final Pattern URI = Pattern.compile("\\b(content|file|https?|data|blob|intent|ftp):[^\\s'\")]*", Pattern.CASE_INSENSITIVE);
    private static final Pattern TOKEN = Pattern.compile("__file/[0-9a-fA-F]+");
    private static final Pattern PATH = Pattern.compile("(^|[\\s(=:'\"\\[,])/(?:[^\\s/()'\"]+/)+[^\\s()'\"]*");
    private static final Pattern QUOTED = Pattern.compile("\"[^\"\\n]*\"|'[^'\\n]{41,}'");
    private static final Pattern FILES = Pattern.compile("[^\\s/\\\\:\"'<>|*?()\\[\\]{}]+\\.(?:" + DOC_EXT + ")(?![\\w.])", Pattern.CASE_INSENSITIVE);

    static String scrub(String s) {
        if (s == null || s.isEmpty()) return "";
        s = URI.matcher(s).replaceAll("$1:" + ELL);
        s = PATH.matcher(s).replaceAll("$1/" + ELL);
        s = TOKEN.matcher(s).replaceAll("__file/" + ELL);
        s = QUOTED.matcher(s).replaceAll("\"" + ELL + "\"");
        return FILES.matcher(s).replaceAll("<file>");
    }

    private static String clip(String s, int n) {
        return s.length() > n ? s.substring(0, n - 1) + ELL : s;
    }

    private static String keyOf(JSONObject o) {
        String s = o.optString("s");
        int nl = s.indexOf('\n');
        return o.optString("w") + "|" + o.optString("e") + "|" + o.optString("m") + "|" + (nl < 0 ? s : s.substring(0, nl));
    }

    /* ---------------- storing ---------------- */

    /** Repeats only count up; a burst of failures is written once, from the journal thread. */
    private static void queue(JSONObject e) {
        boolean start;
        synchronized (pending) {
            String k = keyOf(e);
            for (JSONObject p : pending) if (keyOf(p).equals(k)) { bump(p, e); return; }
            if (pending.size() >= MAX) return;
            start = pending.isEmpty();
            pending.add(e);
        }
        if (start) IO.execute(Journal::drain);
    }

    private static void drain() {
        try { Thread.sleep(300); } catch (InterruptedException ignored) { /* write now */ }
        try { synchronized (Journal.class) { if (file() == null) return; load(); takePending(); save(); } } catch (Throwable ignored) { /* never throws */ }          // before init(): kept pending
    }

    private static void takePending() {
        ArrayList<JSONObject> batch;
        synchronized (pending) { batch = new ArrayList<>(pending); pending.clear(); }
        for (JSONObject e : batch) merge(e);
    }

    private static void bump(JSONObject o, JSONObject e) {
        try { o.put("n", o.optInt("n", 1) + e.optInt("n", 1)); o.put("l", e.optLong("l")); } catch (Exception ignored) { /* plain values */ }
    }

    private static void merge(JSONObject e) {
        String k = keyOf(e);
        for (int i = 0; i < ring.size(); i++) if (keyOf(ring.get(i)).equals(k)) { JSONObject o = ring.remove(i); bump(o, e); ring.add(o); return; }
        ring.add(e);
        while (ring.size() > MAX) ring.remove(0);
    }

    private static File file() {
        return app == null ? null : new File(app.getFilesDir(), FILE);
    }

    private static void load() {
        if (ring != null) return;
        ring = new ArrayList<>();
        File f = file();
        if (f == null || !f.isFile() || f.length() > 4L * MAX_BYTES) return;
        try {
            JSONArray a = new JSONArray(read(f));
            for (int i = 0; i < a.length() && i < MAX; i++) { JSONObject o = a.optJSONObject(i); if (o != null) ring.add(o); }
        } catch (Exception ignored) { /* a broken file: start again */ }
    }

    private static String read(File f) throws Exception {
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) Math.min(f.length(), 16L * MAX_BYTES)];
            int n = 0, k;
            while (n < b.length && (k = in.read(b, n, b.length - n)) > 0) n += k;
            return new String(b, 0, n, StandardCharsets.UTF_8);
        }
    }

    private static void save() {
        File f = file();
        if (f == null) return;
        JSONArray a = new JSONArray();
        for (JSONObject o : ring) a.put(o);
        String s = a.toString();
        while (s.length() > MAX_BYTES && ring.size() > 1) { ring.remove(0); a = new JSONArray(); for (JSONObject o : ring) a.put(o); s = a.toString(); }
        File tmp = new File(f.getPath() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(s.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) { return; }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(f);
    }
}
