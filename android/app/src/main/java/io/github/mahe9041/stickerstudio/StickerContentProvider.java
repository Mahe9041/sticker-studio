package io.github.mahe9041.stickerstudio;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.ArrayList;
import java.util.List;

/**
 * WhatsApp reads packs here. The addresses and column names are fixed by WhatsApp and follow Meta's published sample
 * (github.com/WhatsApp/stickers); the code is our own. Only apps holding com.whatsapp.sticker.READ get in (see the manifest).
 */
public final class StickerContentProvider extends ContentProvider {
    private static final String[] PACK_COLUMNS = {
        "sticker_pack_identifier", "sticker_pack_name", "sticker_pack_publisher", "sticker_pack_icon",
        "android_play_store_link", "ios_app_download_link", "sticker_pack_publisher_email", "sticker_pack_publisher_website",
        "sticker_pack_privacy_policy_website", "sticker_pack_license_agreement_website",
        "image_data_version", "whatsapp_will_not_cache_stickers", "animated_sticker_pack",
    };
    private static final String[] STICKER_COLUMNS = {"sticker_file_name", "sticker_emoji", "sticker_accessibility_text", "sticker_sound_file_name"};

    static String authority(Context c) {
        return c.getPackageName() + ".stickers";
    }

    static PackStore store(Context c) {
        return new PackStore(new File(c.getFilesDir(), "packs"));
    }

    private Context context() {
        Context c = getContext();
        if (c == null) throw new IllegalStateException("not attached");
        return c;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        Route r = Route.of(uri.getPathSegments());
        MatrixCursor out;
        switch (r.kind) {
            case ALL_PACKS:
                out = packs(store(context()).all());
                break;
            case ONE_PACK: {
                List<Pack> one = new ArrayList<>();
                Pack p = store(context()).get(r.id);
                if (p != null) one.add(p);
                out = packs(one);
                break;
            }
            case STICKERS: {
                out = new MatrixCursor(STICKER_COLUMNS);
                Pack p = store(context()).get(r.id);
                if (p != null) for (Pack.Sticker s : p.stickers) out.addRow(new Object[] {s.file, s.emojis, s.alt, null});
                break;
            }
            default:
                throw new IllegalArgumentException("Unknown address");
        }
        out.setNotificationUri(context().getContentResolver(), uri);
        return out;
    }

    private static MatrixCursor packs(List<Pack> list) {
        MatrixCursor out = new MatrixCursor(PACK_COLUMNS);
        for (Pack p : list) {
            out.addRow(new Object[] {p.id, p.name, p.publisher, Pack.TRAY, "", "", "", "", "", "", String.valueOf(p.version), 0, p.animated ? 1 : 0});
        }
        return out;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        Route r = Route.of(uri.getPathSegments());
        File f = r.kind == Route.Kind.FILE && "r".equals(mode) ? store(context()).file(r.id, r.file) : null;
        if (f == null) throw new FileNotFoundException("No such sticker");
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public AssetFileDescriptor openAssetFile(Uri uri, String mode) throws FileNotFoundException {
        ParcelFileDescriptor fd = openFile(uri, mode);
        return new AssetFileDescriptor(fd, 0, fd.getStatSize());
    }

    @Override
    public String getType(Uri uri) {
        Route r = Route.of(uri.getPathSegments());
        String own = "/vnd." + authority(context()) + ".";
        switch (r.kind) {
            case ALL_PACKS: return "vnd.android.cursor.dir" + own + "metadata";
            case ONE_PACK: return "vnd.android.cursor.item" + own + "metadata";
            case STICKERS: return "vnd.android.cursor.dir" + own + "stickers";
            case FILE: return Pack.TRAY.equals(r.file) ? "image/png" : "image/webp";
            default: return null;
        }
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
