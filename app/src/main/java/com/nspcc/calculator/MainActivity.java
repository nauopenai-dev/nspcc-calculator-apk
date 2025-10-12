package com.nspcc.calculator;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import java.io.OutputStream;

public class MainActivity extends AppCompatActivity {

    private WebView webView;
    private byte[] pendingBytes;
    private ActivityResultLauncher<Intent> createDocB64;
    private NativeBridge nativeBridge;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        setContentView(webView);

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);

        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new InterceptingClient());
        nativeBridge = new NativeBridge();
        webView.addJavascriptInterface(nativeBridge, "Native");

        createDocB64 = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result == null) {
                pendingBytes = null;
                return;
            }
            if (result.getResultCode() == Activity.RESULT_OK) {
                Intent data = result.getData();
                if (data == null) {
                    pendingBytes = null;
                    return;
                }
                Uri uri = data.getData();
                if (uri == null) {
                    pendingBytes = null;
                    return;
                }
                byte[] bytes = pendingBytes;
                pendingBytes = null;
                if (bytes == null) {
                    Toast.makeText(this, "Нет данных для сохранения", Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    OutputStream out = getContentResolver().openOutputStream(uri);
                    if (out != null) {
                        try {
                            out.write(bytes);
                            out.flush();
                        } finally {
                            out.close();
                        }
                        Toast.makeText(this, "Файл сохранён", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, "Ошибка сохранения: доступ запрещён", Toast.LENGTH_LONG).show();
                    }
                } catch (Exception e) {
                    Toast.makeText(this, "Ошибка сохранения: " + (e.getMessage() != null ? e.getMessage() : ""), Toast.LENGTH_LONG).show();
                }
            } else {
                pendingBytes = null;
            }
        });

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

        if ("app".equalsIgnoreCase(scheme) && "save".equalsIgnoreCase(host)) {
            String path = uri.getPath() != null ? uri.getPath() : "";
            if ("/docb64".equals(path)) {
                Toast.makeText(this, "Обновите приложение: используйте кнопку «Скачать (Word)»", Toast.LENGTH_SHORT).show();
                return true;
            }
        }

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

    private void createDocFromBytes(byte[] bytes, Intent intent) {
        if (bytes == null || intent == null) {
            Toast.makeText(this, "Ошибка сохранения: пустые данные", Toast.LENGTH_LONG).show();
            return;
        }
        pendingBytes = bytes;
        if (createDocB64 != null) {
            createDocB64.launch(intent);
        } else {
            pendingBytes = null;
            Toast.makeText(this, "Ошибка сохранения: запуск недоступен", Toast.LENGTH_LONG).show();
        }
    }

    @SuppressWarnings("unused")
    private class NativeBridge {
        private final DocsBridge docsBridge = new DocsBridge();

        @JavascriptInterface
        public DocsBridge docs() {
            return docsBridge;
        }

        @JavascriptInterface
        public void saveBase64(String b64, String display, String mime) {
            docsBridge.saveBase64(b64, display, mime);
        }
    }

    @SuppressWarnings("unused")
    private class DocsBridge {
        @JavascriptInterface
        public void saveBase64(final String b64, final String display, final String mime) {
            runOnUiThread(() -> {
                try {
                    byte[] data = Base64.decode(b64 != null ? b64 : "", Base64.DEFAULT);
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    String type = (mime != null && !mime.trim().isEmpty()) ? mime : "application/msword";
                    intent.setType(type);
                    String fileName = (display != null && !display.trim().isEmpty()) ? display : "document.docx";
                    intent.putExtra(Intent.EXTRA_TITLE, fileName);
                    createDocFromBytes(data, intent);
                } catch (IllegalArgumentException e) {
                    Toast.makeText(MainActivity.this, "Ошибка Base64: " + (e.getMessage() != null ? e.getMessage() : ""), Toast.LENGTH_LONG).show();
                } catch (Throwable t) {
                    Toast.makeText(MainActivity.this, "Ошибка Base64: " + (t.getMessage() != null ? t.getMessage() : ""), Toast.LENGTH_LONG).show();
                }
            });
        }
    }
}
