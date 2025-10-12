package com.nspcc.calculator;

import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.FirebaseApp;

public class MainActivity extends AppCompatActivity {

    private WebView webView;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        try {
            FirebaseApp.initializeApp(this);
        } catch (Exception ignored) {
            // Firebase config is missing in CI — допускаем работу без него
        }

        webView = new WebView(this);
        setContentView(webView);

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);

        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new InterceptingClient());

        webView.loadUrl("file:///android_asset/index.html");
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    private class InterceptingClient extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            return handleUri(request.getUrl());
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, String url) {
            return handleUri(Uri.parse(url));
        }
    }

    /** Возвращает true, если ссылку обработали сами (не надо грузить в WebView). */
    private boolean handleUri(Uri uri) {
        if (uri == null) return false;

        String scheme = uri.getScheme() != null ? uri.getScheme() : "";
        String host   = uri.getHost()   != null ? uri.getHost()   : "";

        // Прямые схемы приложений
        if ("tg".equalsIgnoreCase(scheme) || "whatsapp".equalsIgnoreCase(scheme)) {
            return launchExternal(uri);
        }

        // Веб-эндпоинты мессенджеров
        if ("wa.me".equalsIgnoreCase(host)
                || "api.whatsapp.com".equalsIgnoreCase(host)
                || "web.whatsapp.com".equalsIgnoreCase(host)
                || "t.me".equalsIgnoreCase(host)
                || "telegram.me".equalsIgnoreCase(host)
                || "web.telegram.org".equalsIgnoreCase(host)) {
            return launchExternal(uri);
        }

        // Остальное пусть откроет сам WebView
        return false;
    }

    private boolean launchExternal(Uri uri) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, uri);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return true;
        } catch (ActivityNotFoundException e) {
            // Нет приложения — пробуем безопасный веб-фоллбэк
            String s = uri.toString();

            if (s.startsWith("whatsapp://") || s.contains("wa.me") || s.contains("api.whatsapp.com")) {
                String phone = uri.getQueryParameter("phone");
                String text  = uri.getQueryParameter("text");
                Uri web = Uri.parse("https://wa.me/" + (phone != null ? phone : ""));
                if (text != null && !text.isEmpty()) {
                    web = web.buildUpon().appendQueryParameter("text", text).build();
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, web));
                    return true;
                } catch (Exception ignored) {}
            } else if (s.startsWith("tg://") || s.contains("t.me") || s.contains("telegram.me")) {
                String user = uri.getQueryParameter("domain");
                String text = uri.getQueryParameter("text");
                Uri web = Uri.parse("https://t.me/" + (user != null ? user : ""));
                if (text != null && !text.isEmpty()) {
                    web = web.buildUpon().appendQueryParameter("text", text).build();
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, web));
                    return true;
                } catch (Exception ignored) {}
            }
        }

        // Даже если ничего не вышло — считаем перехваченным, чтобы WebView не показывал 404.
        return true;
    }
}
