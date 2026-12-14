package uz.bitik.muharrir;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * Serves the private copies kept for favourite files (files that came from temporary
 * sources such as Telegram). Lives in the app's own storage; not exported, so other apps
 * can read a file only when Bitik grants it while sharing / "open with".
 * URIs look like content://uz.bitik.muharrir.fav/<id>/<file name>.
 */
public class FavProvider extends ContentProvider {
    static final String AUTH = "uz.bitik.muharrir.fav";

    static File root(Context c) {
        return new File(c.getFilesDir(), "fav");
    }

    static Uri uriFor(String id, String name) {
        return new Uri.Builder().scheme("content").authority(AUTH).appendPath(id).appendPath(name).build();
    }

    /** Resolves a provider URI to its file, refusing anything outside the favourites folder. */
    static File fileFor(Context c, Uri u) throws FileNotFoundException {
        if (u == null || !AUTH.equals(u.getAuthority())) throw new FileNotFoundException();
        List<String> seg = u.getPathSegments();
        if (seg.size() != 2) throw new FileNotFoundException();
        File base = root(c), f = new File(new File(base, seg.get(0)), seg.get(1));
        try {
            if (!f.getCanonicalPath().startsWith(base.getCanonicalPath() + File.separator)) throw new FileNotFoundException();
        } catch (IOException e) {
            throw new FileNotFoundException();
        }
        if (!f.isFile()) throw new FileNotFoundException();
        return f;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        File f;
        try { f = fileFor(getContext(), uri); } catch (FileNotFoundException e) { return null; }
        String[] cols = projection != null ? projection : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.getName();
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
        }
        c.addRow(row);
        return c;
    }

    @Override
    public String getType(Uri uri) {
        String name = uri.getLastPathSegment();
        if (name != null && name.contains(".")) {
            String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT));
            if (m != null) return m;
        }
        return "application/octet-stream";
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (mode != null && !mode.equals("r")) throw new SecurityException("read-only");
        return ParcelFileDescriptor.open(fileFor(getContext(), uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Uri insert(Uri uri, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
}
