package io.github.mahe9041.stickerstudio;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Drives the real app on an emulator without WhatsApp: the page loads, a pack goes through the bridge, the provider gives it back.
 * A plain Instrumentation, so the tests need no library either. Run by ci/emulator.sh, which also reads the pack from outside.
 */
public final class SmokeTest extends Instrumentation {
    static final String PACK = "smoke-1";
    private MainActivity app;

    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override
    public void onStart() {
        Bundle out = new Bundle();
        try {
            run();
            out.putString("result", "ok");
            finish(Activity.RESULT_OK, out);
        } catch (Exception | AssertionError e) {
            android.util.Log.e("SmokeTest", "failed", e);
            out.putString("result", "failed: " + e);
            finish(Activity.RESULT_CANCELED, out);
        }
    }

    private void run() throws Exception {
        Context c = getTargetContext();
        app = (MainActivity) startActivitySync(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));

        until("the page draws itself", "document.readyState==='complete' && document.querySelector('#app').childElementCount>0");
        is("the origin is secure", "isSecureContext && 'indexedDB' in window && location.href==='" + Site.HOME + "'");
        is("the bridge answers", "StickerApp.version().length>0");
        is("the save bridge is hidden from the page", "typeof StickerFiles==='undefined'");
        workerReadsFiles(c);

        byte[] still = picture(512, Bitmap.CompressFormat.WEBP);
        byte[] tray = picture(96, Bitmap.CompressFormat.PNG);
        js("window.seen=[]; addEventListener('stickerapp',e=>seen.push(e.detail))");
        for (int round = 1; round <= 2; round++) {
            send(still, tray, 3);
            until("commit " + round + " is answered", "seen.length===" + round);
            is("there is no WhatsApp here", "seen[" + (round - 1) + "].state==='no-whatsapp' && seen[" + (round - 1) + "].packId==='" + PACK + "'");
        }
        send(still, tray, 4); // says four, sends three
        until("the short pack is answered", "seen.length===3");
        is("the short pack is refused", "seen[2].state==='error' && seen[2].message.length>0");

        Uri root = Uri.parse("content://" + StickerContentProvider.authority(c));
        try (Cursor q = c.getContentResolver().query(Uri.withAppendedPath(root, "metadata/" + PACK), null, null, null, null)) {
            check("one pack", q != null && q.getCount() == 1 && q.moveToFirst());
            check("version went up", "2".equals(q.getString(q.getColumnIndexOrThrow("image_data_version"))));
        }
        try (Cursor q = c.getContentResolver().query(Uri.withAppendedPath(root, "stickers/" + PACK), null, null, null, null)) {
            check("three stickers", q != null && q.getCount() == 3);
        }
        check("same bytes", Arrays.equals(still, read(c, Uri.withAppendedPath(root, "stickers_asset/" + PACK + "/01.webp"))));

        String name = "smoke-" + System.currentTimeMillis() + ".png";
        js("(()=>{const b=Uint8Array.from(atob('" + base64(tray) + "'),x=>x.charCodeAt(0)); const a=document.createElement('a');"
            + "a.href=URL.createObjectURL(new Blob([b])); a.download='" + name + "'; a.click()})()");
        boolean saved = false;
        for (int i = 0; i < 40 && !saved; i++) {
            SystemClock.sleep(250);
            try (Cursor q = c.getContentResolver().query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, null, "_display_name=? AND _size=" + tray.length, new String[] {name}, null)) {
                saved = q != null && q.getCount() == 1;
            }
        }
        check("a blob: link lands in Downloads", saved);
    }

    /** The face cutter lives in a worker; its files take another road through the WebView than the page's. */
    private void workerReadsFiles(Context c) throws Exception {
        String wasm = null;
        for (String f : c.getAssets().list("www/assets")) if (f.endsWith(".wasm")) wasm = f;
        check("the site has a wasm file", wasm != null);
        js("(()=>{const code=\"fetch('" + Site.HOME + "assets/" + wasm + "').then(async r=>postMessage(r.status+r.headers.get('content-type')+((await r.arrayBuffer()).byteLength>1000)),e=>postMessage(String(e)))\";"
            + "const w=new Worker(URL.createObjectURL(new Blob([code]))); w.onmessage=e=>{window.fromWorker=e.data}; w.onerror=e=>{window.fromWorker='error '+e.message}})()");
        until("the worker answers", "'fromWorker' in window");
        String got = js("fromWorker");
        check("a worker can read bundled files, got " + got, "\"200application/wasmtrue\"".equals(got));
    }

    private void send(byte[] still, byte[] tray, int count) throws Exception {
        StringBuilder s = new StringBuilder("StickerApp.beginPack(JSON.stringify({id:'" + PACK + "',name:'Smoke',publisher:'Sticker Studio',animated:false,count:" + count + "}));");
        s.append("StickerApp.addFile('" + PACK + "','tray.png','" + base64(tray) + "','','');");
        for (int i = 1; i <= 3; i++) s.append("StickerApp.addFile('" + PACK + "','s" + i + ".webp','" + base64(still) + "','\uD83D\uDE00','a test');");
        js(s + "StickerApp.commitPack('" + PACK + "')");
    }

    private static byte[] picture(int side, Bitmap.CompressFormat format) {
        Bitmap b = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.YELLOW);
        new Canvas(b).drawCircle(side / 2f, side / 2f, side / 3f, p);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(format, 80, out);
        return out.toByteArray();
    }

    private static byte[] read(Context c, Uri u) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            byte[] part = new byte[8192];
            for (int n = in.read(part); n >= 0; n = in.read(part)) out.write(part, 0, n);
        }
        return out.toByteArray();
    }

    private static String base64(byte[] b) {
        return Base64.encodeToString(b, Base64.NO_WRAP);
    }

    private String js(String code) throws InterruptedException {
        String[] out = new String[1];
        CountDownLatch done = new CountDownLatch(1);
        runOnMainSync(() -> app.web.evaluateJavascript(code, v -> {
            out[0] = v;
            done.countDown();
        }));
        check("the page answers", done.await(30, TimeUnit.SECONDS));
        return out[0];
    }

    private void is(String what, String expression) throws InterruptedException {
        check(what, "true".equals(js(expression)));
    }

    private void until(String what, String expression) throws InterruptedException {
        for (int i = 0; i < 120; i++) {
            if ("true".equals(js(expression))) return;
            SystemClock.sleep(500);
        }
        throw new AssertionError(what);
    }

    private static void check(String what, boolean ok) {
        if (!ok) throw new AssertionError(what);
        android.util.Log.i("SmokeTest", "ok: " + what);
    }
}
