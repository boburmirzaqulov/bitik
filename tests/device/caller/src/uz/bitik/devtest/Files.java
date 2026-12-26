package uz.bitik.devtest;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Serves the sample files bundled in assets/ as content://<authority>/<name>, read-only. */
public class Files extends ContentProvider {
    static volatile int slow;          // ms; a drive in the network, an app that Android has to start first

    @Override public boolean onCreate() { return true; }

    private String name(Uri uri) throws FileNotFoundException {
        String n = uri.getLastPathSegment();
        if (n == null || n.contains("/") || n.startsWith(".")) throw new FileNotFoundException(String.valueOf(uri));
        return n;
    }

    /* assets are compressed in the APK, so each file is copied out once and served from there */
    private File file(Uri uri) throws FileNotFoundException {
        String n = name(uri);
        File f = new File(getContext().getCacheDir(), n);
        if (f.isFile()) return f;
        File tmp = new File(getContext().getCacheDir(), n + ".tmp");
        try (InputStream in = getContext().getAssets().open("samples/" + n); OutputStream out = new FileOutputStream(tmp)) {
            byte[] b = new byte[65536];
            int k;
            while ((k = in.read(b)) > 0) out.write(b, 0, k);
        } catch (Exception e) {
            tmp.delete();
            throw new FileNotFoundException(n);
        }
        if (!tmp.renameTo(f)) throw new FileNotFoundException(n);
        return f;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("read-only");
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String sel, String[] args, String sort) {
        android.os.SystemClock.sleep(slow);
        File f;
        try { f = file(uri); } catch (FileNotFoundException e) { return null; }
        String[] cols = projection != null ? projection : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = letters(uri.getQueryParameter("long")) + f.getName();
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
        }
        MatrixCursor c = new MatrixCursor(cols, 1);
        c.addRow(row);
        return c;
    }

    private static String letters(String n) {
        return n == null ? "" : new String(new char[Integer.parseInt(n)]).replace('\0', 'n');
    }

    @Override
    public String getType(Uri uri) {
        String n = uri.getLastPathSegment();
        return Caller.mimeOf(n == null ? "" : n);
    }

    @Override public Uri insert(Uri uri, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
