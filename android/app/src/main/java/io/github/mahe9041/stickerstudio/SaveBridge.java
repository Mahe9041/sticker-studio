package io.github.mahe9041.stickerstudio;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * A WebView cannot save blob: links itself. app-page.js catches them and sends the bytes here in pieces;
 * they go to Downloads/Sticker Studio. Not part of the page's contract.
 */
final class SaveBridge {
    private static final String FOLDER = "Sticker Studio";
    private static final long MAX = 64L * 1024 * 1024;
    private final MainActivity app;
    private OutputStream out;
    private Uri uri;
    private File file;
    private long left;

    SaveBridge(MainActivity app) {
        this.app = app;
    }

    /** False when nothing may be sent. */
    @JavascriptInterface
    public synchronized boolean begin(String name, double size) {
        if (!app.trusted()) return false;
        drop();
        String safe = Site.saveName(name);
        if (safe == null || !(size > 0 && size <= MAX)) return fail();
        left = (long) size;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, safe);
                v.put(MediaStore.MediaColumns.MIME_TYPE, Site.mime(safe));
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER);
                v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                ContentResolver files = app.getContentResolver();
                uri = files.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                out = uri == null ? null : files.openOutputStream(uri);
            } else {
                if (app.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    app.askForStorage();
                    return false;
                }
                File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FOLDER);
                if (!dir.isDirectory() && !dir.mkdirs()) return fail();
                int dot = safe.lastIndexOf('.');
                File f = new File(dir, safe);
                for (int i = 1; f.exists(); i++) f = new File(dir, safe.substring(0, dot) + " (" + i + ")" + safe.substring(dot));
                file = f;
                out = new FileOutputStream(f);
            }
        } catch (IOException | RuntimeException e) {
            return fail();
        }
        return out != null || fail();
    }

    @JavascriptInterface
    public synchronized boolean piece(String base64) {
        if (!app.trusted() || out == null) return false;
        try {
            byte[] b = Base64.decode(base64, Base64.NO_WRAP);
            left -= b.length;
            if (left < 0) return fail();
            out.write(b);
            return true;
        } catch (IOException | RuntimeException e) {
            return fail();
        }
    }

    @JavascriptInterface
    public synchronized boolean end() {
        if (!app.trusted() || out == null) return false;
        try {
            if (left != 0) return fail();
            out.close();
            out = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.IS_PENDING, 0);
                app.getContentResolver().update(uri, v, null, null);
            } else {
                MediaScannerConnection.scanFile(app, new String[] {file.getPath()}, null, null);
            }
            uri = null;
            file = null;
            return true;
        } catch (IOException | RuntimeException e) {
            return fail();
        }
    }

    private boolean fail() {
        drop();
        app.say(R.string.save_failed);
        return false;
    }

    /** Leaves no half files behind. */
    private void drop() {
        try {
            if (out != null) out.close();
        } catch (IOException e) {
            // it is thrown away anyway
        }
        try {
            if (uri != null) app.getContentResolver().delete(uri, null, null);
            if (file != null && !file.delete()) file.deleteOnExit();
        } catch (RuntimeException e) {
            // the system cleans pending files up after a week
        }
        out = null;
        uri = null;
        file = null;
    }
}
