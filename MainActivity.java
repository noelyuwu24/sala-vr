package com.homevr.app;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.graphics.*;
import android.util.Base64;
import android.util.SparseArray;
import android.widget.FrameLayout;
import androidx.webkit.JavaScriptReplyProxy;
import androidx.webkit.WebViewCompat;
import java.io.ByteArrayOutputStream;
import java.util.Collections;
import org.json.JSONArray;
import org.json.JSONException;
import android.view.*;
import android.webkit.*;
import androidx.webkit.WebViewAssetLoader;

public class MainActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net";
    private WebView web;
    private FrameLayout raiz;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        web = new WebView(this);
        raiz = new FrameLayout(this);
        raiz.addView(web);
        setContentView(raiz);
        WebViewCompat.addWebMessageListener(web, "Nav", Collections.singleton("https://" + HOST),
            (view, msg, origem, principal, resposta) -> { if (principal) comando(msg.getData(), resposta); });
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);

        final WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this)).build();
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                return loader.shouldInterceptRequest(r.getUrl());
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest r) {
                if (HOST.equals(r.getOrigin().getHost()) && temCamera())
                    r.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE});
                else r.deny();
            }
        });

        if (temCamera()) abrir();
        else requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
    }

    private final SparseArray<WebView> abas = new SparseArray<>();
    private final SparseArray<Integer> ultima = new SparseArray<>();

    private void comando(String json, JavaScriptReplyProxy resposta) {
        try {
            JSONArray a = new JSONArray(json);
            String cmd = a.getString(0);
            final int id = a.getInt(1);
            if (cmd.equals("brilho")) {
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = (float) a.getDouble(2);
                getWindow().setAttributes(lp);
                return;
            }
            if (cmd.equals("volume")) {
                android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, a.getInt(2) > 0
                    ? android.media.AudioManager.ADJUST_RAISE : android.media.AudioManager.ADJUST_LOWER, 0);
                return;
            }
            if (cmd.equals("android")) {
                startActivity(new android.content.Intent(a.getString(2).equals("wifi")
                    ? android.provider.Settings.ACTION_WIFI_SETTINGS
                    : android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));
                return;
            }
            if (cmd.equals("app")) {
                android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_MAIN)
                    .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
                    .setPackage("com.netflix.mediaclient")
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                if (a.getString(2).startsWith("https://www.netflix.com/")) {
                    i = new android.content.Intent(android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(a.getString(2)))
                        .setPackage("com.netflix.mediaclient")
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                }
                try {
                    startActivity(i);
                } catch (android.content.ActivityNotFoundException x) {
                    android.widget.Toast.makeText(this, "Instale o app da Netflix", android.widget.Toast.LENGTH_LONG).show();
                }
                return;
            }
            WebView w = abas.get(id);
            if (cmd.equals("abrir")) {
                w = new WebView(this);
                w.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
                w.setFocusable(false);
                CookieManager.getInstance().setAcceptThirdPartyCookies(w, true);
                w.getSettings().setJavaScriptEnabled(true);
                w.getSettings().setDomStorageEnabled(true);
                w.setWebViewClient(new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                        return !r.getUrl().toString().startsWith("http");
                    }
                    @Override
                    public void doUpdateVisitedHistory(WebView v, String url, boolean reload) {
                        resposta.postMessage(new JSONArray().put("url").put(id).put(url).toString());
                    }
                });
                raiz.addView(w, 0, new FrameLayout.LayoutParams(960, 600));
                abas.put(id, w);
                w.loadUrl(a.getString(2));
            } else if (w == null) {
                return;
            } else if (cmd.equals("url")) {
                w.loadUrl(a.getString(2));
            } else if (cmd.equals("digitar")) {
                w.evaluateJavascript("(function(t){var e=document.activeElement;if(!e||!('value' in e))return;"
                    + "var p=e.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype;"
                    + "Object.getOwnPropertyDescriptor(p,'value').set.call(e,t);"
                    + "e.dispatchEvent(new Event('input',{bubbles:true}));})("
                    + org.json.JSONObject.quote(a.getString(2)) + ")", null);
            } else if (cmd.equals("avancar")) {
                if (w.canGoForward()) w.goForward();
            } else if (cmd.equals("recarregar")) {
                w.reload();
            } else if (cmd.equals("voltar")) {
                if (w.canGoBack()) w.goBack();
            } else if (cmd.equals("rolar")) {
                w.evaluateJavascript("scrollBy(0," + a.getInt(2) + ")", null);
            } else if (cmd.equals("fechar")) {
                raiz.removeView(w);
                w.destroy();
                abas.remove(id);
            } else if (cmd.equals("toque")) {
                float x = (float) a.getDouble(2) * 960, y = (float) a.getDouble(3) * 600;
                long t = SystemClock.uptimeMillis();
                w.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
                w.dispatchTouchEvent(MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0));
            } else if (cmd.equals("foto")) {
                Bitmap b = Bitmap.createBitmap(480, 300, Bitmap.Config.RGB_565);
                Canvas c = new Canvas(b);
                c.drawColor(Color.WHITE);
                c.scale(0.5f, 0.5f);
                c.translate(-w.getScrollX(), -w.getScrollY());
                w.draw(c);
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                b.compress(Bitmap.CompressFormat.JPEG, 60, o);
                b.recycle();
                int marca = java.util.Arrays.hashCode(o.toByteArray());
                if (Integer.valueOf(marca).equals(ultima.get(id))) {
                    resposta.postMessage(new JSONArray().put("igual").put(id).toString());
                    return;
                }
                ultima.put(id, marca);
                resposta.postMessage(new JSONArray().put("foto").put(id)
                    .put(Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP)).toString());
            }
        } catch (JSONException e) {
            android.util.Log.e("HomeVR", "comando", e);
        }
    }

    private boolean temCamera() {
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void abrir() { web.loadUrl("https://" + HOST + "/assets/index.html"); }

    @Override
    public void onRequestPermissionsResult(int c, String[] p, int[] r) { abrir(); }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean controle = KeyEvent.isGamepadButton(k)
            || (e.getSource() & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD;
        if (controle && k != KeyEvent.KEYCODE_VOLUME_UP && k != KeyEvent.KEYCODE_VOLUME_DOWN) {
            boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
            web.evaluateJavascript("window.nativeBtn&&nativeBtn(" + k + "," + down + ")", null);
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    private static float maior(MotionEvent e, int... eixos) {
        float m = 0;
        for (int a : eixos) if (Math.abs(e.getAxisValue(a)) > Math.abs(m)) m = e.getAxisValue(a);
        return m;
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) {
            float x = maior(e, MotionEvent.AXIS_X, MotionEvent.AXIS_Z, MotionEvent.AXIS_RX, MotionEvent.AXIS_HAT_X);
            float y = maior(e, MotionEvent.AXIS_Y, MotionEvent.AXIS_RZ, MotionEvent.AXIS_RY, MotionEvent.AXIS_HAT_Y);
            web.evaluateJavascript("window.nativeAxis&&nativeAxis(" + x + "," + y + ")", null);
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    @Override
    protected void onPause() {
        CookieManager.getInstance().flush();   // grava os logins
        super.onPause();
    }

    @Override
    public void onWindowFocusChanged(boolean foco) {
        super.onWindowFocusChanged(foco);
        if (foco) getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
    }
}
