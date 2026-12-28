package com.homevr.app;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.app.Presentation;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.AudioManager;
import android.net.Uri;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.provider.Settings;
import android.widget.Toast;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;
import org.json.JSONObject;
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
        gl = new GLSurfaceView(this);
        gl.setEGLContextClientVersion(2);
        gl.setPreserveEGLContextOnPause(true);
        gl.setRenderer(new Desenho());
        gl.setRenderMode(GLSurfaceView.RENDERMODE_WHEN_DIRTY);
        raiz.addView(gl);
        web.setBackgroundColor(0);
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

    private static final int LW = 960, LH = 600;
    private final Map<Integer, Aba> abas = new ConcurrentHashMap<>();
    private volatile String quads = "{}";
    private GLSurfaceView gl;

    static class Aba { int tex; SurfaceTexture st; VirtualDisplay vd; Presentation p; WebView w; FrameLayout quadro; View cheia; WebChromeClient.CustomViewCallback sair; }

    private void novaAba(final int id, final String url, final JavaScriptReplyProxy resposta) {
        final Aba a = new Aba();
        abas.put(id, a);
        gl.queueEvent(() -> {
            int[] t = new int[1];
            GLES20.glGenTextures(1, t, 0);
            a.tex = t[0];
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, a.tex);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            SurfaceTexture st = new SurfaceTexture(a.tex);
            st.setDefaultBufferSize(LW, LH);
            st.setOnFrameAvailableListener(x -> gl.requestRender());
            a.st = st;
            runOnUiThread(() -> {
                if (abas.get(id) != a) return;
                a.vd = ((DisplayManager) getSystemService(DISPLAY_SERVICE)).createVirtualDisplay("aba" + id, LW, LH, url.contains("netflix.com") ? 160 : 240,
                    new Surface(st), DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                    | DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION);
                a.p = new Presentation(this, a.vd.getDisplay());
                a.w = new WebView(a.p.getContext());
                WebSettings s = a.w.getSettings();
                s.setJavaScriptEnabled(true);
                s.setDomStorageEnabled(true);
                s.setMediaPlaybackRequiresUserGesture(false);
                CookieManager.getInstance().setAcceptThirdPartyCookies(a.w, true);
                if (url.contains("netflix.com")) {   // modo "site para computador"
                    s.setUserAgentString(s.getUserAgentString()
                        .replaceFirst("\\(Linux; Android[^)]*\\)", "(X11; Linux x86_64)")
                        .replace("Version/4.0 ", "").replace(" Mobile", ""));
                    s.setUseWideViewPort(true);
                    s.setLoadWithOverviewMode(true);
                }
                a.w.setWebChromeClient(new WebChromeClient() {
                    @Override
                    public void onShowCustomView(View v, WebChromeClient.CustomViewCallback cb) {
                        a.cheia = v;
                        a.sair = cb;
                        a.quadro.addView(v, new FrameLayout.LayoutParams(LW, LH));
                        resposta.postMessage(new JSONArray().put("cheia").put(id).put(true).toString());
                    }
                    @Override
                    public void onHideCustomView() {
                        if (a.cheia == null) return;
                        a.quadro.removeView(a.cheia);
                        a.cheia = null;
                        a.sair.onCustomViewHidden();
                        resposta.postMessage(new JSONArray().put("cheia").put(id).put(false).toString());
                    }
                    @Override
                    public void onPermissionRequest(PermissionRequest r) {
                        String h = r.getOrigin().getHost();
                        if (h != null && (h.equals("netflix.com") || h.endsWith(".netflix.com")))
                            r.grant(new String[]{PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID});
                        else r.deny();
                    }
                });
                a.w.setWebViewClient(new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                        return !r.getUrl().toString().startsWith("http");
                    }
                    @Override
                    public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                        runOnUiThread(() -> recreate());   // recomeça em vez de fechar o app
                        return true;
                    }
                    @Override
                    public void doUpdateVisitedHistory(WebView v, String u, boolean reload) {
                        resposta.postMessage(new JSONArray().put("url").put(id).put(u).toString());
                    }
                });
                a.quadro = new FrameLayout(a.p.getContext());
                a.quadro.addView(a.w);
                a.p.setContentView(a.quadro);
                a.p.show();
                a.w.loadUrl(url);
            });
        });
    }

    private void fecharAba(int id) {
        final Aba a = abas.remove(id);
        if (a == null) return;
        if (a.w != null) { a.w.destroy(); a.p.dismiss(); a.vd.release(); }
        gl.queueEvent(() -> {
            if (a.st != null) a.st.release();
            GLES20.glDeleteTextures(1, new int[]{a.tex}, 0);
        });
        gl.requestRender();
    }

    // Desenha as páginas atrás do app, nos "buracos" transparentes da sala
    class Desenho implements GLSurfaceView.Renderer {
        private int prog, aPos, aUv, uM, largura, altura;
        private final FloatBuffer pos = buffer(), uv = buffer();
        private final float[] m = new float[16];

        private FloatBuffer buffer() {
            return ByteBuffer.allocateDirect(2048).order(ByteOrder.nativeOrder()).asFloatBuffer();
        }
        private int shader(int tipo, String fonte) {
            int s = GLES20.glCreateShader(tipo);
            GLES20.glShaderSource(s, fonte);
            GLES20.glCompileShader(s);
            return s;
        }
        @Override
        public void onSurfaceCreated(GL10 x, EGLConfig c) {
            prog = GLES20.glCreateProgram();
            GLES20.glAttachShader(prog, shader(GLES20.GL_VERTEX_SHADER,
                "attribute vec2 p; attribute vec2 t; uniform mat4 m; varying vec2 v;"
                + "void main(){ v=(m*vec4(t,0.,1.)).xy; gl_Position=vec4(p,0.,1.); }"));
            GLES20.glAttachShader(prog, shader(GLES20.GL_FRAGMENT_SHADER,
                "#extension GL_OES_EGL_image_external : require\n"
                + "precision mediump float; uniform samplerExternalOES s; varying vec2 v;"
                + "void main(){ gl_FragColor=texture2D(s,v); }"));
            GLES20.glLinkProgram(prog);
            aPos = GLES20.glGetAttribLocation(prog, "p");
            aUv = GLES20.glGetAttribLocation(prog, "t");
            uM = GLES20.glGetUniformLocation(prog, "m");
        }
        @Override
        public void onSurfaceChanged(GL10 x, int w, int h) { largura = w; altura = h; GLES20.glViewport(0, 0, w, h); }

        @Override
        public void onDrawFrame(GL10 x) {
            GLES20.glDisable(GLES20.GL_SCISSOR_TEST);
            GLES20.glClearColor(0, 0, 0, 1);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            for (Aba a : abas.values()) if (a.st != null) a.st.updateTexImage();
            GLES20.glUseProgram(prog);
            GLES20.glEnableVertexAttribArray(aPos);
            GLES20.glEnableVertexAttribArray(aUv);
            try {
                JSONObject q = new JSONObject(quads);
                JSONArray ordem = q.optJSONArray("ordem");
                for (int k = 0; ordem != null && k < ordem.length(); k++) {
                    JSONObject j = ordem.getJSONObject(k);
                    Aba a = abas.get(j.getInt("id"));
                    if (a == null || a.st == null) continue;
                    a.st.getTransformMatrix(m);
                    GLES20.glUniformMatrix4fv(uM, 1, false, m, 0);
                    GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, a.tex);
                    JSONArray olhos = j.getJSONArray("olhos");
                    for (int e = 0; e < olhos.length(); e++) {
                        GLES20.glEnable(GLES20.GL_SCISSOR_TEST);
                        GLES20.glScissor(e * largura / olhos.length(), 0, largura / olhos.length(), altura);
                        desenhaGrade(olhos.getJSONArray(e));
                    }
                }
            } catch (JSONException ex) {
                android.util.Log.e("HomeVR", "quads", ex);
            }
        }
        // grade de 8 x 5 pedaços (9 x 6 pontos)
        private void desenhaGrade(JSONArray g) throws JSONException {
            if (g.length() < 108) return;
            for (int l = 0; l < 5; l++) {
                pos.clear(); uv.clear();
                for (int c = 0; c <= 8; c++) for (int d = 0; d <= 1; d++) {
                    int n = ((l + d) * 9 + c) * 2;
                    pos.put((float) g.getDouble(n)).put((float) g.getDouble(n + 1));
                    uv.put(c / 8f).put(1 - (l + d) / 5f);
                }
                pos.position(0); uv.position(0);
                GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, pos);
                GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, 0, uv);
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 18);
            }
        }
    }

    private void comando(String json, JavaScriptReplyProxy resposta) {
        try {
            JSONArray a = new JSONArray(json);
            String cmd = a.getString(0);
            if (cmd.equals("quads")) { quads = a.getString(2); gl.requestRender(); return; }
            int id = a.getInt(1);
            if (cmd.equals("brilho")) {
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = (float) a.getDouble(2);
                getWindow().setAttributes(lp);
            } else if (cmd.equals("volume")) {
                AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                    a.getInt(2) > 0 ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0);
            } else if (cmd.equals("android")) {
                startActivity(new Intent(a.getString(2).equals("wifi")
                    ? Settings.ACTION_WIFI_SETTINGS : Settings.ACTION_BLUETOOTH_SETTINGS));
            } else if (cmd.equals("app")) {
                Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                if (a.getString(2).startsWith("https://www.netflix.com/"))
                    i = new Intent(Intent.ACTION_VIEW, Uri.parse(a.getString(2)));
                try {
                    startActivity(i.setPackage("com.netflix.mediaclient").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (ActivityNotFoundException x) {
                    Toast.makeText(this, "Instale o app da Netflix", Toast.LENGTH_LONG).show();
                }
            } else if (cmd.equals("abrir")) {
                novaAba(id, a.getString(2), resposta);
            } else if (cmd.equals("fechar")) {
                fecharAba(id);
            } else {
                Aba aba = abas.get(id);
                if (aba == null || aba.w == null) return;
                WebView w = aba.w;
                if (cmd.equals("url")) w.loadUrl(a.getString(2));
                else if (cmd.equals("voltar")) {
                    if (aba.cheia != null) w.getWebChromeClient().onHideCustomView();
                    else if (w.canGoBack()) w.goBack();
                }
                else if (cmd.equals("avancar")) { if (w.canGoForward()) w.goForward(); }
                else if (cmd.equals("recarregar")) w.reload();
                else if (cmd.equals("rolar")) w.evaluateJavascript("scrollBy(0," + a.getInt(2) + ")", null);
                else if (cmd.equals("toque")) {
                    float x = (float) a.getDouble(2) * LW, y = (float) a.getDouble(3) * LH;
                    long t = SystemClock.uptimeMillis();
                    aba.quadro.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0));
                    aba.quadro.dispatchTouchEvent(MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x, y, 0));
                } else if (cmd.equals("digitar")) {
                    w.evaluateJavascript("(function(t){var e=document.activeElement;if(!e||!('value' in e))return;"
                        + "var p=e.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype;"
                        + "Object.getOwnPropertyDescriptor(p,'value').set.call(e,t);"
                        + "e.dispatchEvent(new Event('input',{bubbles:true}));})("
                        + JSONObject.quote(a.getString(2)) + ")", null);
                }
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
        gl.onPause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        gl.onResume();
    }

    @Override
    public void onWindowFocusChanged(boolean foco) {
        super.onWindowFocusChanged(foco);
        if (foco) getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
    }
}
