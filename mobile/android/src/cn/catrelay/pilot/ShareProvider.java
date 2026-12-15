package cn.catrelay.pilot;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.UUID;

/** Non-exported. A caller needs the per-file URI grant on a camera/share intent. */
public final class ShareProvider extends ContentProvider {
    private static final String AUTHORITY = BuildConfig.APPLICATION_ID + ".files";
    private static final String PATH = "/(?:photo-[a-f0-9]{32}\\.jpg|poster-[a-f0-9]{32}\\.png)";

    private static File folder(Context context) {
        return new File(context.getCacheDir(), "cat-relay-exchange");
    }

    static File create(Context context, boolean photo) throws IOException {
        File dir = folder(context);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("No cache");
        File[] files = dir.listFiles();
        if (files != null) {
            long expire = System.currentTimeMillis() - 86400000L;
            for (File old : files) {
                if (("/" + old.getName()).matches(PATH) && old.lastModified() < expire) old.delete();
            }
        }
        String id = UUID.randomUUID().toString().replace("-", "");
        File file = new File(dir, photo ? "photo-" + id + ".jpg" : "poster-" + id + ".png");
        if (!file.createNewFile()) throw new IOException("File unavailable");
        return file;
    }

    static Uri uri(File file) {
        return new Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(file.getName()).build();
    }

    private File file(Uri uri) {
        String path = uri.getEncodedPath();
        if (!"content".equals(uri.getScheme()) || !AUTHORITY.equals(uri.getEncodedAuthority())
                || uri.getEncodedQuery() != null || uri.getEncodedFragment() != null
                || path == null || !path.matches(PATH)) {
            throw new IllegalArgumentException("Unknown file");
        }
        return new File(folder(getContext()), path.substring(1));
    }

    @Override public boolean onCreate() { return true; }

    @Override public String getType(Uri uri) {
        return file(uri).getName().endsWith(".png") ? "image/png" : "image/jpeg";
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
                                  String[] selectionArgs, String sortOrder) {
        File f = file(uri);
        String[] fields = projection == null
                ? new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
        MatrixCursor cursor = new MatrixCursor(fields);
        if (f.isFile()) {
            MatrixCursor.RowBuilder row = cursor.newRow();
            for (String field : fields) {
                if (OpenableColumns.DISPLAY_NAME.equals(field))
                    row.add(f.getName().endsWith(".png") ? "楼下猫屋-爱心接力.png" : "photo.jpg");
                else if (OpenableColumns.SIZE.equals(field)) row.add(f.length());
                else row.add(null);
            }
        }
        return cursor;
    }

    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = file(uri);
        if (!f.isFile()) throw new FileNotFoundException();
        int flags = ParcelFileDescriptor.MODE_READ_ONLY;
        if (!"r".equals(mode)) {
            if (!f.getName().endsWith(".jpg") || !mode.matches("r?w[t]?"))
                throw new FileNotFoundException("Read only");
            flags = mode.startsWith("r") ? ParcelFileDescriptor.MODE_READ_WRITE : ParcelFileDescriptor.MODE_WRITE_ONLY;
            if (!"rw".equals(mode)) flags |= ParcelFileDescriptor.MODE_TRUNCATE;
        }
        return ParcelFileDescriptor.open(f, flags);
    }

    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String where, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String where, String[] args) { throw new UnsupportedOperationException(); }
}
