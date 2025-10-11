package com.nspcc.calculator;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.webkit.WebResourceRequest;
import android.widget.Toast;

// в onCreate(...) ПОСЛЕ настроек webView:
webView.setWebViewClient(new WebViewClient() {
    @Override
    public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
        Uri uri = request.getUrl();
        String scheme = uri.getScheme() != null ? uri.getScheme() : "";

        // 1) whatsapp://  tg://   (родные схемы приложений)
        if (scheme.equalsIgnoreCase("whatsapp") || scheme.equalsIgnoreCase("tg")) {
            return launchExternal(uri);
        }

        // 2) wa.me / api.whatsapp.com / t.me — открыть во внешнем приложении/браузере
        String host = uri.getHost() != null ? uri.getHost() : "";
        if (host.equalsIgnoreCase("wa.me")
                || host.equalsIgnoreCase("api.whatsapp.com")
                || host.equalsIgnoreCase("t.me")) {
            return launchExternal(uri);
        }

        // 3) http/https — по умолчанию оставляем в WebView
        return false;
    }
});

private boolean launchExternal(Uri uri) {
    try {
        Intent i = new Intent(Intent.ACTION_VIEW, uri);
        startActivity(i);
        return true; // мы обработали ссылку
    } catch (ActivityNotFoundException e) {
        // Фоллбэк на Play Маркет
        String pkg = null;
        String s = uri.toString();
        if (s.startsWith("whatsapp://") || s.contains("wa.me") || s.contains("api.whatsapp.com")) {
            pkg = "com.whatsapp";
        } else if (s.startsWith("tg://") || s.contains("t.me")) {
            pkg = "org.telegram.messenger";
        }
        if (pkg != null) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("market://details?id=" + pkg)));
                return true;
            } catch (Exception ignored) { }
        }
        Toast.makeText(this, "Нет подходящего приложения для открытия ссылки", Toast.LENGTH_SHORT).show();
        return true;
    }
}

