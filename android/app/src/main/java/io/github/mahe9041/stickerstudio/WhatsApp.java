package io.github.mahe9041.stickerstudio;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;

/** What WhatsApp and WhatsApp Business expect from a sticker app. Contract from github.com/WhatsApp/stickers. */
final class WhatsApp {
    static final String NORMAL = "com.whatsapp";
    static final String BUSINESS = "com.whatsapp.w4b";

    private WhatsApp() { }

    static List<String> installed(Context c) {
        List<String> out = new ArrayList<>();
        for (String app : new String[] {NORMAL, BUSINESS}) {
            try {
                if (c.getPackageManager().getApplicationInfo(app, 0).enabled) out.add(app);
            } catch (PackageManager.NameNotFoundException e) {
                // not on this phone
            }
        }
        return out;
    }

    /** Asks that WhatsApp whether it holds the pack already. Slow; not for the main thread. */
    static boolean has(Context c, String app, String packId) {
        Uri ask = new Uri.Builder().scheme("content").authority(app + ".provider.sticker_whitelist_check").appendPath("is_whitelisted")
            .appendQueryParameter("authority", StickerContentProvider.authority(c)).appendQueryParameter("identifier", packId).build();
        try (Cursor answer = c.getContentResolver().query(ask, null, null, null, null)) {
            if (answer == null || !answer.moveToFirst()) return false;
            int column = answer.getColumnIndex("result");
            return column >= 0 && answer.getInt(column) == 1;
        } catch (RuntimeException e) {
            return false; // an old WhatsApp without this question
        }
    }

    static boolean anyHas(Context c, String packId) {
        for (String app : installed(c)) if (has(c, app, packId)) return true;
        return false;
    }

    static Intent addPack(Context c, String app, Pack p) {
        return new Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK")
            .setPackage(app)
            .putExtra("sticker_pack_id", p.id)
            .putExtra("sticker_pack_authority", StickerContentProvider.authority(c))
            .putExtra("sticker_pack_name", p.name);
    }
}
