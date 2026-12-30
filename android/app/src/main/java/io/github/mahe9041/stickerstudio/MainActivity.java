package io.github.mahe9041.stickerstudio;

import android.Manifest;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ServiceWorkerClient;
import android.webkit.ServiceWorkerController;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The whole app: our own site, from inside the APK, in a WebView. The app has no internet permission. */
public final class MainActivity extends Activity {
    private static final int PICK = 1;
    private static final int CAMERA = 2;
    private static final int ADD_PACK = 3;
    private static final int STORAGE = 4;
    private static final int OLDEST_WEBVIEW = 94; // the site is built for ES2022

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    WebView web;
    /** Only our own pages can load here at all; the bridges check again all the same. */
    private volatile boolean trusted = true;
    private ValueCallback<Uri[]> chosen;
    private Uri shot;
    private Pack offered;
    private String offeredTo;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        CameraFile.clear(this);
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(getColor(R.color.ground));
        web = new WebView(this);
        web.setBackgroundColor(getColor(R.color.ground));
        frame.addView(web, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(frame);
        keepClearOfBars(frame);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setGeolocationEnabled(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        web.setWebViewClient(new Pages());
        web.setWebChromeClient(new Chrome());
        // Files that a web worker asks for come through this client, not through the page's. The face cutter is a worker.
        ServiceWorkerController.getInstance().setServiceWorkerClient(new ServiceWorkerClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebResourceRequest request) {
                return serve(request);
            }
        });
        web.addJavascriptInterface(new StickerBridge(this), "StickerApp");
        web.addJavascriptInterface(new SaveBridge(this), "StickerFiles");

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        }
        if (state == null || web.restoreState(state) == null) web.loadUrl(Site.HOME);
        warnAboutOldWebView(s.getUserAgentString());
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        web.saveState(state);
    }

    @Override
    protected void onDestroy() {
        worker.shutdown();
        web.destroy();
        super.onDestroy();
    }

    // ---- for the bridges (any thread)

    boolean trusted() {
        return trusted;
    }

    String appVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "0";
        }
    }

    void background(Runnable work) {
        if (!worker.isShutdown()) worker.execute(work);
    }

    /** Fires the page's 'stickerapp' event. */
    void tell(String packId, String state, String message) {
        String detail;
        try {
            JSONObject o = new JSONObject().put("packId", packId == null ? "" : packId).put("state", state);
            if (message != null) o.put("message", message);
            detail = o.toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        runOnUiThread(() -> {
            if (!isDestroyed() && trusted) web.evaluateJavascript("dispatchEvent(new CustomEvent('stickerapp',{detail:" + detail + "}))", null);
        });
    }

    void say(int text) {
        runOnUiThread(() -> Toast.makeText(this, text, Toast.LENGTH_LONG).show());
    }

    void packChanged(String id) {
        Uri all = new Uri.Builder().scheme("content").authority(StickerContentProvider.authority(this)).appendPath("metadata").build();
        getContentResolver().notifyChange(all, null);
        getContentResolver().notifyChange(Uri.withAppendedPath(all, Uri.encode(id)), null);
    }

    void askForStorage() {
        runOnUiThread(() -> requestPermissions(new String[] {Manifest.permission.WRITE_EXTERNAL_STORAGE}, STORAGE));
    }

    /** Opens WhatsApp's own question. With both WhatsApps on the phone, asks which one first. */
    void offer(Pack pack, List<String> apps) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (offered != null) {
                tell(pack.id, "error", "Answer the open WhatsApp question first.");
                return;
            }
            offered = pack;
            if (apps.size() == 1) {
                openWhatsApp(apps.get(0));
                return;
            }
            String[] names = {getString(R.string.whatsapp), getString(R.string.whatsapp_business)};
            new AlertDialog.Builder(this).setTitle(R.string.which_whatsapp)
                .setItems(names, (d, i) -> openWhatsApp(apps.get(i)))
                .setOnCancelListener(d -> answer("cancelled", null))
                .show();
        });
    }

    private void openWhatsApp(String app) {
        offeredTo = app;
        try {
            startActivityForResult(WhatsApp.addPack(this, app, offered), ADD_PACK);
        } catch (ActivityNotFoundException | SecurityException e) {
            answer("error", "This WhatsApp is too old for sticker packs. Update it and try again.");
        }
    }

    private void answer(String state, String message) {
        Pack p = offered;
        offered = null;
        if (p != null) tell(p.id, state, message);
    }

    // ---- answers from other apps

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == ADD_PACK) {
            whatsAppAnswered(result, data);
        } else if (request == PICK) {
            give(result == RESULT_OK ? picked(data) : null);
        } else if (request == CAMERA) {
            boolean ok = result == RESULT_OK && shot != null && CameraFile.taken(this, shot);
            give(ok ? new Uri[] {shot} : null);
        }
    }

    private void whatsAppAnswered(int result, Intent data) {
        if (offered == null) return;
        String why = null;
        try {
            if (data != null) why = data.getStringExtra("validation_error");
        } catch (RuntimeException e) {
            // extras we cannot read; treat as no reason given
        }
        if (result == RESULT_OK) {
            answer("added", null);
        } else if (why != null) {
            answer("error", why);
        } else {
            // Some versions say "cancelled" after adding, so ask.
            String id = offered.id;
            String app = offeredTo;
            background(() -> {
                boolean in = WhatsApp.has(this, app, id);
                runOnUiThread(() -> answer(in ? "added" : "cancelled", null));
            });
        }
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] names, int[] results) {
        super.onRequestPermissionsResult(request, names, results);
        if (request == STORAGE) say(results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED ? R.string.save_again : R.string.save_failed);
    }

    // ---- photos and videos

    private void give(Uri[] files) {
        ValueCallback<Uri[]> to = chosen;
        chosen = null;
        if (to != null) to.onReceiveValue(files);
    }

    private static Uri[] picked(Intent data) {
        if (data == null) return null;
        List<Uri> out = new ArrayList<>();
        ClipData many = data.getClipData();
        if (many != null) for (int i = 0; i < many.getItemCount(); i++) out.add(many.getItemAt(i).getUri());
        else out.add(data.getData());
        List<Uri> good = new ArrayList<>();
        for (Uri u : out) if (u != null && "content".equals(u.getScheme())) good.add(u); // never file://
        return good.isEmpty() ? null : good.toArray(new Uri[0]);
    }

    private boolean openCamera(boolean video) {
        shot = CameraFile.fresh(this, video);
        Intent i = new Intent(video ? MediaStore.ACTION_VIDEO_CAPTURE : MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, shot);
        if (video) i.putExtra(MediaStore.EXTRA_DURATION_LIMIT, 10);
        i.setClipData(ClipData.newRawUri("", shot));
        i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return open(i, CAMERA);
    }

    private boolean openPicker(boolean images, boolean videos, boolean many) {
        String type = images == videos ? "*/*" : images ? "image/*" : "video/*";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && (images || videos)) {
            Intent i = new Intent(MediaStore.ACTION_PICK_IMAGES);
            if (images != videos) i.setType(type);
            if (many) i.putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, Math.min(10, MediaStore.getPickImagesMaxLimit()));
            if (open(i, PICK)) return true;
        }
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, many);
        if (images && videos) i.putExtra(Intent.EXTRA_MIME_TYPES, new String[] {"image/*", "video/*"});
        return open(i, PICK);
    }

    private boolean open(Intent i, int request) {
        try {
            startActivityForResult(i, request);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    private final class Chrome extends WebChromeClient {
        @Override
        public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> to, FileChooserParams params) {
            give(null); // an older question that never got its answer
            chosen = to;
            boolean images = false;
            boolean videos = false;
            for (String t : params.getAcceptTypes()) {
                if (t.startsWith("image/")) images = true;
                if (t.startsWith("video/")) videos = true;
            }
            boolean many = params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE;
            if (params.isCaptureEnabled() && images != videos && openCamera(videos)) return true;
            if (!openPicker(images, videos, many)) give(null);
            return true;
        }
    }

    // ---- our site

    private final class Pages extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            return serve(request);
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri u = request.getUrl();
            if (Site.ours(u.getScheme(), u.getHost(), u.getPort())) return false;
            String scheme = String.valueOf(u.getScheme());
            if (request.isForMainFrame() && (scheme.equals("https") || scheme.equals("http") || scheme.equals("mailto"))) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, u).addCategory(Intent.CATEGORY_BROWSABLE));
                } catch (ActivityNotFoundException e) {
                    say(R.string.no_app);
                }
            }
            return true; // nothing foreign ever opens inside the app
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap icon) {
            trusted = Site.ours(url);
        }

        @TargetApi(Build.VERSION_CODES.O)
        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            // Big photos can use up a small phone's memory. Start the page again instead of closing the app.
            recreate();
            return true;
        }
    }

    /** Runs on WebView threads. Every web address gets its answer here; nothing goes to a network. */
    private WebResourceResponse serve(WebResourceRequest request) {
        Uri u = request.getUrl();
        String scheme = u.getScheme();
        if (!"https".equals(scheme) && !"http".equals(scheme)) return null; // blob: and data: stay inside the WebView
        if (!Site.ours(scheme, u.getHost(), u.getPort()) || !"GET".equals(request.getMethod())) return refuse(403, "Forbidden");
        String path = u.getPath();
        try {
            if (Site.APP_SCRIPT.equals(path)) return ok("text/javascript", getResources().openRawResource(R.raw.app_page));
            String asset = Site.asset(path);
            if (asset == null) return refuse(404, "Not Found");
            String mime = Site.mime(asset);
            InputStream in = getAssets().open(asset);
            return ok(mime, mime.equals("text/html") ? withAppScript(in) : in);
        } catch (IOException e) {
            return refuse(404, "Not Found");
        }
    }

    private static InputStream withAppScript(InputStream in) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        byte[] part = new byte[8192];
        try (InputStream from = in) {
            for (int n = from.read(part); n >= 0; n = from.read(part)) all.write(part, 0, n);
        }
        String page = all.toString("UTF-8").replaceFirst("<head>", "<head><script src=\"" + Site.APP_SCRIPT + "\"></script>");
        return new ByteArrayInputStream(page.getBytes(StandardCharsets.UTF_8));
    }

    private static WebResourceResponse ok(String mime, InputStream body) {
        return new WebResourceResponse(mime, Site.charset(mime), 200, "OK", Collections.singletonMap("X-Content-Type-Options", "nosniff"), body);
    }

    private static WebResourceResponse refuse(int code, String reason) {
        return new WebResourceResponse("text/plain", "utf-8", code, reason, Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
    }

    // ---- the window

    private void back() {
        if (web.canGoBack()) web.goBack();
        else moveTaskToBack(true); // like the home button, so work in progress stays
    }

    /** Android 12 and older. Newer versions use the callback registered in onCreate. */
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Override
    public void onBackPressed() {
        back();
    }

    /** Android 15 draws apps behind the bars. The page stays between them, and above the keyboard. */
    private void keepClearOfBars(View frame) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return; // older windows do this by themselves
        getWindow().setDecorFitsSystemWindows(false);
        frame.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
            v.setPadding(i.left, i.top, i.right, i.bottom);
            return WindowInsets.CONSUMED;
        });
    }

    private void warnAboutOldWebView(String agent) {
        Matcher m = Pattern.compile("Chrome/(\\d{1,5})").matcher(agent == null ? "" : agent);
        if (m.find() && Integer.parseInt(m.group(1)) < OLDEST_WEBVIEW) {
            new AlertDialog.Builder(this).setMessage(R.string.old_webview).setPositiveButton(android.R.string.ok, null).show();
        }
    }
}
