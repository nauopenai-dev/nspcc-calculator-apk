package com.nspcc.calculator;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private WebView webView;
    private byte[] pendingBytes;
    private ActivityResultLauncher<Intent> createDocB64;
    private NativeBridge nativeBridge;
    private final ExecutorService fileExecutor = Executors.newSingleThreadExecutor();
    private File filesCacheDir;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_main);

        webView = findViewById(R.id.webview);
        final Button literatureButton = findViewById(R.id.btnOpenLiterature);

        FirebaseApp.initializeApp(this);
        FirebaseAuth auth = FirebaseAuth.getInstance();
        FirebaseFirestore firestore = FirebaseFirestore.getInstance();

        auth.signInAnonymously().addOnCompleteListener(task -> {
            if (!task.isSuccessful() && auth.getCurrentUser() == null) {
                literatureButton.setVisibility(View.GONE);
                return;
            }
            firestore.collection("config")
                    .document("public")
                    .get()
                    .addOnSuccessListener(snap -> {
                        String url = snap.getString("literatureUrl");
                        if (url != null && !url.trim().isEmpty()) {
                            literatureButton.setVisibility(View.VISIBLE);
                            literatureButton.setOnClickListener(v ->
                                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))));
                        } else {
                            literatureButton.setVisibility(View.GONE);
                        }
                    });
        });

        filesCacheDir = new File(getCacheDir(), "filesCache");
        if (filesCacheDir != null && !filesCacheDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            filesCacheDir.mkdirs();
        }

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        //noinspection deprecation
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            cm.setAcceptThirdPartyCookies(webView, true);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        }

        WebView.setWebContentsDebuggingEnabled(true);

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

    @Override
    protected void onDestroy() {
        super.onDestroy();
        fileExecutor.shutdownNow();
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

    private void showToast(final String message) {
        runOnUiThread(() -> Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show());
    }

    private File ensureCacheDir() {
        if (filesCacheDir == null) {
            filesCacheDir = new File(getCacheDir(), "filesCache");
        }
        if (!filesCacheDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            filesCacheDir.mkdirs();
        }
        return filesCacheDir;
    }

    private static String extractExtension(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        if (trimmed.isEmpty()) return null;
        int queryIndex = trimmed.indexOf('?');
        if (queryIndex >= 0) {
            trimmed = trimmed.substring(0, queryIndex);
        }
        int dot = trimmed.lastIndexOf('.');
        if (dot >= 0 && dot < trimmed.length() - 1) {
            return trimmed.substring(dot + 1);
        }
        return null;
    }

    private static String normalizeExtension(String ext) {
        if (ext == null) return null;
        String lower = ext.toLowerCase(Locale.ROOT);
        switch (lower) {
            case "jpeg":
                return "jpg";
            case "jpg":
            case "png":
            case "webp":
            case "gif":
            case "bmp":
            case "pdf":
                return lower;
            default:
                return null;
        }
    }

    private String chooseExtension(String type, String displayName, String url) {
        String ext = normalizeExtension(extractExtension(displayName));
        if (ext != null) return ext;
        ext = normalizeExtension(extractExtension(url));
        if (ext != null) return ext;
        if ("pdf".equalsIgnoreCase(type)) return "pdf";
        if ("img".equalsIgnoreCase(type) || "image".equalsIgnoreCase(type)) return "jpg";
        return "bin";
    }

    private static boolean isImageExt(String ext) {
        if (ext == null) return false;
        switch (ext.toLowerCase(Locale.ROOT)) {
            case "jpg":
            case "jpeg":
            case "png":
            case "webp":
            case "gif":
            case "bmp":
                return true;
            default:
                return false;
        }
    }

    private static String sanitizeFileName(String original, String ext) {
        String name = original != null ? original.trim() : "";
        if (name.isEmpty()) {
            name = "file";
        }
        name = name.replaceAll("[\\\\/:*?\"<>|]+", "_");
        name = name.replaceAll("\\s+", "_");
        if (name.length() > 40) {
            name = name.substring(0, 40);
        }
        String cleanedExt = ext != null ? ext.replaceAll("[^A-Za-z0-9]", "") : "";
        if (!cleanedExt.isEmpty()) {
            String suffix = "." + cleanedExt.toLowerCase(Locale.ROOT);
            if (!name.toLowerCase(Locale.ROOT).endsWith(suffix)) {
                name += suffix;
            }
        }
        return name;
    }

    private static String hashUrl(String url) {
        if (url == null) return "";
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(url.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < bytes.length && i < 16; i++) {
                sb.append(String.format(Locale.US, "%02x", bytes[i]));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(url.hashCode());
        }
    }

    private File downloadToCache(String url, String type, String displayName) throws IOException {
        File dir = ensureCacheDir();
        String ext = chooseExtension(type, displayName, url);
        if (ext == null || ext.isEmpty()) {
            ext = "bin";
        }
        String safeName = sanitizeFileName(displayName, ext);
        String hash = hashUrl(url);
        File target = new File(dir, hash + "_" + safeName);
        if (target.exists() && target.length() > 0) {
            return target;
        }
        File tmp = File.createTempFile("dl", ".tmp", dir);
        boolean success = false;
        try {
            downloadToFile(url, tmp);
            if (target.exists()) {
                //noinspection ResultOfMethodCallIgnored
                target.delete();
            }
            if (!tmp.renameTo(target)) {
                throw new IOException("Не удалось сохранить файл");
            }
            success = true;
            return target;
        } finally {
            if (!success && tmp.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        }
    }

    private void downloadToFile(String urlStr, File target) throws IOException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(urlStr).openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.connect();
            int code = connection.getResponseCode();
            if (code >= 400) {
                throw new IOException("HTTP " + code);
            }
            try (InputStream in = new BufferedInputStream(connection.getInputStream());
                 FileOutputStream out = new FileOutputStream(target)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
                out.flush();
            }
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private void openFileWithViewer(File file, String type, String ext) {
        runOnUiThread(() -> {
            try {
                String mime;
                String normalizedExt = ext != null ? ext.toLowerCase(Locale.ROOT) : "";
                if ("pdf".equalsIgnoreCase(type) || "pdf".equals(normalizedExt)) {
                    mime = "application/pdf";
                } else if ("img".equalsIgnoreCase(type) || "image".equalsIgnoreCase(type) || isImageExt(normalizedExt)) {
                    mime = "image/*";
                } else {
                    mime = "application/octet-stream";
                }
                Uri uri = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".fileprovider", file);
                Intent intent = new Intent(Intent.ACTION_VIEW);
                intent.setDataAndType(uri, mime);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(intent, "Открыть файл"));
            } catch (ActivityNotFoundException e) {
                showToast("Не найдено приложение для открытия файла");
            }
        });
    }

    @SuppressWarnings("unused")
    private class NativeBridge {
        private final DocsBridge docsBridge = new DocsBridge();
        private final FilesBridge filesBridge = new FilesBridge();

        @JavascriptInterface
        public DocsBridge docs() {
            return docsBridge;
        }

        @JavascriptInterface
        public FilesBridge files() {
            return filesBridge;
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

    @SuppressWarnings("unused")
    private class FilesBridge {
        @JavascriptInterface
        public void openCached(final String url, final String type, final String displayName) {
            if (url == null || url.trim().isEmpty()) {
                return;
            }
            fileExecutor.execute(() -> {
                try {
                    File file = downloadToCache(url, type, displayName);
                    if (file != null) {
                        String ext = chooseExtension(type, displayName, url);
                        openFileWithViewer(file, type, ext);
                    } else {
                        showToast("Не удалось загрузить файл");
                    }
                } catch (IOException e) {
                    showToast("Ошибка загрузки: " + (e.getMessage() != null ? e.getMessage() : ""));
                } catch (Exception e) {
                    showToast("Ошибка: " + (e.getMessage() != null ? e.getMessage() : ""));
                }
            });
        }
    }
}
import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
