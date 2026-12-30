package io.github.mahe9041.stickerstudio;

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
import java.util.regex.Pattern;

/**
 * Private files that the camera app may write to, so a photo taken for a sticker never lands in the gallery.
 * Not exported: the camera gets a one-time permission with the intent.
 */
public final class CameraFile extends ContentProvider {
    private static final Pattern NAME = Pattern.compile("(photo-\\d{1,19}\\.jpg|video-\\d{1,19}\\.mp4)");

    /** The address for a new shot. Earlier shots stay until the next start, because the page may read them again. */
    static Uri fresh(Context c, boolean video) {
        String name = video ? "video-" + System.currentTimeMillis() + ".mp4" : "photo-" + System.currentTimeMillis() + ".jpg";
        return Uri.parse("content://" + c.getPackageName() + ".camera/" + name);
    }

    static void clear(Context c) {
        File[] old = folder(c).listFiles();
        if (old != null) for (File f : old) if (!f.delete()) f.deleteOnExit();
    }

    static boolean taken(Context c, Uri uri) {
        return new File(folder(c), String.valueOf(uri.getLastPathSegment())).length() > 0;
    }

    private static File folder(Context c) {
        return new File(c.getCacheDir(), "camera");
    }

    private File file(Uri uri) throws FileNotFoundException {
        Context c = getContext();
        String name = uri.getLastPathSegment();
        if (c == null || name == null || !NAME.matcher(name).matches()) throw new FileNotFoundException();
        File dir = folder(c);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new FileNotFoundException();
        return new File(dir, name);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.parseMode(mode));
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        MatrixCursor out = new MatrixCursor(new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        try {
            File f = file(uri);
            out.addRow(new Object[] {f.getName(), f.length()});
        } catch (FileNotFoundException e) {
            // an empty answer
        }
        return out;
    }

    @Override
    public String getType(Uri uri) {
        return String.valueOf(uri.getLastPathSegment()).endsWith(".mp4") ? "video/mp4" : "image/jpeg";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
}
