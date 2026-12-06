package com.myworkinghours.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.*;
import android.widget.FrameLayout;
import android.widget.Toast;
import java.io.*;

public class MainActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net";
    private static final String HOME = "https://" + HOST + "/assets/index.html";
    private static final int PICK = 101, SAVE = 102;
    private WebView web;
    private ValueCallback<Uri[]> chooser;
    private byte[] pendingExport;
    private boolean full = false;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xff111720);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(bars.left,bars.top,bars.right,bars.bottom);
            } else {
                v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return WindowInsets.CONSUMED;
        });
        web = new WebView(this);
        web.setBackgroundColor(0xff111720);
        root.addView(web, new FrameLayout.LayoutParams(-1,-1));
        setContentView(root);
        if (android.os.Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        else getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        root.requestApplyInsets();
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setBlockNetworkLoads(false);
        settings.setSupportZoom(false);
        web.addJavascriptInterface(new NativeBridge(), "MwhAndroid");
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                if ("https".equals(u.getScheme()) && HOST.equals(u.getHost()) && "/assets/index.html".equals(u.getPath())) {
                    try { return new WebResourceResponse("text/html", "UTF-8", getAssets().open("index.html")); }
                    catch(IOException e) { return blocked(); }
                }
                return blocked();
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                if (HOME.equals(u.toString())) return false;
                if (request.isForMainFrame()) openExternal(u);
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if(chooser != null) chooser.onReceiveValue(null);
                chooser = callback;
                try { startActivityForResult(params.createIntent(), PICK); }
                catch(Exception e) { chooser.onReceiveValue(null); chooser = null; }
                return true;
            }
        });
        web.loadUrl(HOME);
    }
    private WebResourceResponse blocked() {
        return new WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", java.util.Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
    }
    private void openExternal(Uri u) {
        if (!"https".equals(u.getScheme()) && !"http".equals(u.getScheme()) && !"tg".equals(u.getScheme())) return;
        try { startActivity(new Intent(Intent.ACTION_VIEW,u)); }
        catch(Exception e) { Toast.makeText(this,"Не удалось открыть ссылку",Toast.LENGTH_SHORT).show(); }
    }
    private void setFullscreen(boolean enabled) {
        full = enabled;
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            android.view.WindowInsetsController c = getWindow().getInsetsController();
            if(c != null) { if(enabled) { c.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE); c.hide(WindowInsets.Type.systemBars()); } else c.show(WindowInsets.Type.systemBars()); }
        } else getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | (enabled ? View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY : 0));
        web.evaluateJavascript("window.dispatchEvent(new CustomEvent('mwhnativefullscreen',{detail:"+enabled+"}));",null);
    }
    private class NativeBridge {
        @JavascriptInterface public void openLink(String url) { runOnUiThread(() -> openExternal(Uri.parse(url))); }
        @JavascriptInterface public void toggleFullscreen() { runOnUiThread(() -> setFullscreen(!full)); }
        @JavascriptInterface public void saveFile(String name, String mime, String encoded) {
            if(encoded == null || encoded.length() > 28000000) { runOnUiThread(() -> Toast.makeText(MainActivity.this,"Файл слишком большой",Toast.LENGTH_SHORT).show()); return; }
            final byte[] bytes;
            try { bytes=Base64.decode(encoded,Base64.DEFAULT); } catch(Exception e) { return; }
            runOnUiThread(() -> {
                if(pendingExport != null) { Toast.makeText(MainActivity.this,"Завершите сохранение предыдущего файла",Toast.LENGTH_SHORT).show(); return; }
                pendingExport=bytes;
                Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime==null || mime.isEmpty()?"application/octet-stream":mime).putExtra(Intent.EXTRA_TITLE,name.replaceAll("[\\\\/]","_"));
                try { startActivityForResult(i,SAVE); } catch(Exception e) { pendingExport=null; Toast.makeText(MainActivity.this,"Не удалось открыть сохранение",Toast.LENGTH_SHORT).show(); }
            });
        }
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data);
        if(request==PICK && chooser!=null) { chooser.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result,data)); chooser=null; }
        if(request==SAVE) {
            byte[] bytes=pendingExport; pendingExport=null;
            if(result==RESULT_OK && data!=null && data.getData()!=null && bytes!=null) {
                try(OutputStream out=getContentResolver().openOutputStream(data.getData())) {
                    if(out==null) throw new IOException(); out.write(bytes);
                    Toast.makeText(this,"Файл сохранён",Toast.LENGTH_SHORT).show();
                } catch(Exception e) { Toast.makeText(this,"Не удалось сохранить файл",Toast.LENGTH_LONG).show(); }
            }
        }
    }
    @Override public void onBackPressed() {
        if(full) { setFullscreen(false); return; }
        web.evaluateJavascript("(function(){const b=document.querySelector('.nav button[data-page=home]');if(b && !b.classList.contains('active')){b.click();return true;}return false;})()", v -> {
            if(!"true".equals(v)) new AlertDialog.Builder(this).setMessage("Закрыть приложение?").setNegativeButton("Отмена",null).setPositiveButton("Закрыть",(d,w)->finish()).show();
        });
    }
}
