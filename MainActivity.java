package com.createfootball.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.webkit.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
    static final String URL = "https://ricardopadillasantamaria.github.io/create-football/";
    static MainActivity instance;
    static boolean visible;

    private WebView web;
    private String bridge = "";
    private boolean asked;
    private boolean loaded;
    private String pending;
    private ValueCallback<Uri[]> fileCallback;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable watch = new Runnable() {
        @Override public void run() {
            readPins(pins -> { if (pins.length() > 0) startBubbles(); });
            handler.postDelayed(this, 2000);
        }
    };

    interface Pins { void got(JSONArray pins); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        instance = this;
        try (InputStream in = getAssets().open("bridge.js")) {
            byte[] data = new byte[in.available()];
            int n = in.read(data);
            bridge = new String(data, 0, n, StandardCharsets.UTF_8);
        } catch (Exception e) { throw new RuntimeException(e); }

        web = new WebView(this);
        web.setFitsSystemWindows(true);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        // Que Android no duerma la web mientras hay burbujas
        web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) {
                loaded = true;
                v.evaluateJavascript("window.cfUnplan&&window.cfUnplan()", null);
                if (pending != null) { goMatch(pending); pending = null; }
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (r.getUrl().toString().startsWith(URL)) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl())); } catch (Exception ignored) { }
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = cb;
                try { startActivityForResult(p.createIntent(), 1); }
                catch (Exception e) { fileCallback = null; return false; }
                return true;
            }
        });
        // El contenedor respeta la barra de estado y la de navegación
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.setBackgroundColor(0xFF0F1317);
        root.setFitsSystemWindows(true);
        root.addView(web);
        setContentView(root);
        web.addJavascriptInterface(new Bridge(), "CFAndroid");
        pending = getIntent().getStringExtra("mid");
        web.loadUrl(URL);
        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
    }

    /** Avisos del juego como notificaciones de Android. */
    class Bridge {
        @JavascriptInterface public void saveVideo(String data, String name, String mime) {
            try {
                byte[] bytes = android.util.Base64.decode(data, android.util.Base64.DEFAULT);
                java.io.OutputStream out;
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    android.content.ContentValues v = new android.content.ContentValues();
                    v.put("_display_name", name);
                    v.put("mime_type", mime);
                    out = getContentResolver().openOutputStream(getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v));
                } else {
                    out = new java.io.FileOutputStream(new java.io.File(getExternalFilesDir(null), name));
                }
                out.write(bytes);
                out.close();
            } catch (Exception e) {
                android.util.Log.e("CF", "saveVideo", e);
            }
        }
        @JavascriptInterface public void notify(String title, String body, String tag, String mid) {
            // En segundo plano, los partidos programados ya los avisa la alarma
            if (!visible && Alarms.planned(MainActivity.this, mid)) return;
            Alarms.show(MainActivity.this, title, body, tag, mid);
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String mid = intent.getStringExtra("mid");
        if (mid == null || mid.isEmpty()) return;
        if (loaded) goMatch(mid); else pending = mid;
    }

    private void goMatch(String id) {
        if (id.isEmpty()) return;
        web.evaluateJavascript("window.cfOpenMatch&&window.cfOpenMatch(" + JSONObject.quote(id) + ")", null);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == 1 && fileCallback != null) {
            fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
            fileCallback = null;
        }
    }

    void readPins(Pins then) {
        web.evaluateJavascript(bridge, json -> {
            try { then.got(new JSONArray(json)); } catch (Exception ignored) { }
        });
    }

    private void startBubbles() {
        if (Settings.canDrawOverlays(this)) {
            if (visible && BubbleService.instance == null)
                startForegroundService(new Intent(this, BubbleService.class));
        } else if (!asked && visible) {
            asked = true;
            new AlertDialog.Builder(this)
                .setTitle("Marcador fuera de la app")
                .setMessage("Para ver el partido fijado al salir, activa «Mostrar sobre otras aplicaciones» para Create Football.")
                .setPositiveButton("Activar", (d, w) -> startActivity(new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))))
                .setNegativeButton("Ahora no", null)
                .show();
        }
    }

    /** Quita también en la web el partido que se ha tirado a la X. */
    void unpin(String id) {
        web.evaluateJavascript("window.cfUnpin&&window.cfUnpin(" + JSONObject.quote(id) + ")", null);
    }

    void openMatch(String id) {
        startActivity(new Intent(this, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        web.evaluateJavascript("(function(id){var a=document.createElement('button');a.dataset.act='match';"
            + "a.dataset.id=id;a.hidden=true;document.body.appendChild(a);a.click();a.remove()})("
            + JSONObject.quote(id) + ")", null);
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        handler.removeCallbacks(watch);
        handler.post(watch);
    }

    @Override protected void onPause() {
        super.onPause();
        handler.removeCallbacks(watch);
    }

    @Override protected void onStart() {
        super.onStart();
        visible = true;
        // Con la app delante avisa el propio juego
        Alarms.cancel(this);
        web.evaluateJavascript("window.cfUnplan&&window.cfUnplan()", null);
    }

    @Override protected void onStop() {
        super.onStop();
        visible = false;
        if (loaded) web.evaluateJavascript("window.cfPlan?window.cfPlan():[]", json -> {
            if (visible) return;
            try { Alarms.schedule(getApplicationContext(), new JSONArray(json)); } catch (Exception ignored) { }
        });
    }

    // Atrás no cierra la app: la deja en segundo plano para que el marcador siga
    @Override public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else moveTaskToBack(true);
    }

    @Override protected void onDestroy() {
        instance = null;
        stopService(new Intent(this, BubbleService.class));
        web.destroy();
        super.onDestroy();
    }
}
