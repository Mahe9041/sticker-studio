package io.github.mahe9041.stickerstudio;

import android.util.Base64;
import android.webkit.JavascriptInterface;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * window.StickerApp for the page: StickerAppBridge in packages/engine/src/types.ts, exactly.
 * Calls arrive one after another on a WebView thread. Every commitPack gets exactly one 'stickerapp' event.
 */
final class StickerBridge {
    /** Base64 of the largest sticker, and a little room. */
    private static final int BASE64_MAX = Pictures.MOVING_MAX / 3 * 4 + 1024;
    private final MainActivity app;
    private PackDraft draft;
    private String badStart;

    StickerBridge(MainActivity app) {
        this.app = app;
    }

    @JavascriptInterface
    public String version() {
        return app.trusted() ? app.appVersion() : "";
    }

    @JavascriptInterface
    public synchronized void beginPack(String json) {
        if (!app.trusted()) return;
        draft = null;
        badStart = null;
        try {
            if (json == null || json.length() > 4096) throw new PackException("The pack details are not readable.");
            JSONObject o = new JSONObject(json);
            Object animated = o.opt("animated");
            Object count = o.opt("count");
            if (!(animated instanceof Boolean) || !(count instanceof Integer)) throw new PackException("The pack details are not complete.");
            draft = new PackDraft(string(o, "id"), string(o, "name"), string(o, "publisher"), (Boolean) animated, (Integer) count);
        } catch (JSONException e) {
            badStart = "The pack details are not readable.";
        } catch (PackException e) {
            badStart = e.getMessage();
        }
    }

    @JavascriptInterface
    public synchronized void addFile(String packId, String name, String base64, String emojis, String alt) {
        if (!app.trusted() || draft == null) return;
        byte[] bytes = null;
        if (base64 != null && base64.length() <= BASE64_MAX) {
            try {
                bytes = Base64.decode(base64, Base64.NO_WRAP);
            } catch (IllegalArgumentException e) {
                // stays null; the draft reports it
            }
        }
        draft.add(packId, name, bytes, emojis, alt);
    }

    @JavascriptInterface
    public synchronized void commitPack(String packId) {
        if (!app.trusted()) return;
        PackDraft mine = draft;
        String why = badStart != null ? badStart : "This pack was not started.";
        draft = null;
        badStart = null;
        if (mine == null) app.tell(packId, "error", why);
        else app.background(() -> keepAndOffer(packId, mine));
    }

    private void keepAndOffer(String packId, PackDraft mine) {
        Pack pack;
        try {
            mine.finish(packId);
            pack = StickerContentProvider.store(app).save(mine, System.currentTimeMillis(), id -> WhatsApp.anyHas(app, id));
        } catch (PackException e) {
            app.tell(packId, "error", e.getMessage());
            return;
        } catch (IOException e) {
            app.tell(packId, "error", "The pack could not be kept. Check your free storage.");
            return;
        }
        app.packChanged(pack.id);
        List<String> apps = WhatsApp.installed(app);
        if (apps.isEmpty()) {
            app.tell(packId, "no-whatsapp", null);
            return;
        }
        List<String> without = new ArrayList<>();
        for (String a : apps) if (!WhatsApp.has(app, a, pack.id)) without.add(a);
        if (without.isEmpty()) app.tell(packId, "added", "This pack is in WhatsApp already. WhatsApp picks up the changes by itself.");
        else app.offer(pack, without);
    }

    private static String string(JSONObject o, String key) {
        Object v = o.opt(key);
        return v instanceof String ? (String) v : null;
    }
}
