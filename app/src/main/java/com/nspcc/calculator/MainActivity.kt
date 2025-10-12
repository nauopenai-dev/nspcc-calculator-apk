package com.nspcc.calculator

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.ktx.Firebase
import com.google.firebase.storage.ktx.storage

class MainActivity : AppCompatActivity() {

  private lateinit var webView: WebView
  private lateinit var jsBridge: JsBridge
  private var fileCallback: ValueCallback<Array<Uri>>? = null

  private val chooserLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
    val callback = fileCallback ?: return@registerForActivityResult
    val uri = result.data?.data
    if (uri != null) {
      callback.onReceiveValue(arrayOf(uri))
    } else {
      callback.onReceiveValue(null)
    }
    fileCallback = null
  }

  @SuppressLint("SetJavaScriptEnabled")
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    FirebaseApp.initializeApp(this)

    webView = WebView(this)
    setContentView(webView)

    val settings = webView.settings
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.allowFileAccess = true
    settings.allowContentAccess = true
    settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
    settings.cacheMode = WebSettings.LOAD_DEFAULT
    settings.setSupportMultipleWindows(false)
    settings.mediaPlaybackRequiresUserGesture = false

    if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
      WebSettingsCompat.setForceDark(settings, WebSettingsCompat.FORCE_DARK_AUTO)
    }

    CookieManager.getInstance().setAcceptCookie(true)

    val fileCache = FileCache(this)
    jsBridge = JsBridge(
      activity = this,
      webView = webView,
      cache = fileCache,
      firestore = Firebase.firestore,
      storage = Firebase.storage
    )

    webView.webViewClient = AppWebViewClient()
    webView.webChromeClient = AppChromeClient()
    webView.addJavascriptInterface(jsBridge, "Native")

    if (savedInstanceState != null) {
      webView.restoreState(savedInstanceState)
    } else {
      webView.loadUrl("file:///android_asset/index.html")
    }
  }

  override fun onSaveInstanceState(outState: Bundle) {
    webView.saveState(outState)
    super.onSaveInstanceState(outState)
  }

  override fun onBackPressed() {
    if (this::webView.isInitialized && webView.canGoBack()) {
      webView.goBack()
    } else {
      super.onBackPressed()
    }
  }

  fun openSystemFileChooser(accept: String, callback: ValueCallback<Array<Uri>>?) {
    fileCallback = callback
    val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
      addCategory(Intent.CATEGORY_OPENABLE)
      type = if (accept.isBlank()) "*/*" else accept.split(",").firstOrNull()?.trim() ?: "*/*"
      putExtra(Intent.EXTRA_MIME_TYPES, accept.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toTypedArray())
    }
    chooserLauncher.launch(Intent.createChooser(intent, getString(R.string.native_file_picker_title)))
  }

  private inner class AppWebViewClient : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
      val uri = request?.url ?: return false
      return handleUri(uri)
    }

    override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
      val uri = url?.let { Uri.parse(it) } ?: return false
      return handleUri(uri)
    }
  }

  private inner class AppChromeClient : WebChromeClient() {
    override fun onShowFileChooser(
      webView: WebView?,
      filePathCallback: ValueCallback<Array<Uri>>?,
      fileChooserParams: FileChooserParams?
    ): Boolean {
      openSystemFileChooser(fileChooserParams?.acceptTypes?.joinToString(",") ?: "", filePathCallback)
      return true
    }
  }

  private fun handleUri(uri: Uri): Boolean {
    val scheme = uri.scheme?.lowercase() ?: ""
    val host = uri.host?.lowercase() ?: ""

    if (scheme == "app" && uri.path == "/file" && host == "open") {
      val payload = uri.getQueryParameter("payload") ?: return true
      jsBridge.files.open(payload)
      return true
    }

    if (scheme in setOf("tg", "whatsapp")) {
      return launchExternal(uri)
    }

    if (host in setOf("wa.me", "api.whatsapp.com", "web.whatsapp.com", "t.me", "telegram.me", "web.telegram.org")) {
      return launchExternal(uri)
    }

    return false
  }

  private fun launchExternal(uri: Uri): Boolean {
    return try {
      val intent = Intent(Intent.ACTION_VIEW, uri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
      startActivity(intent)
      true
    } catch (e: ActivityNotFoundException) {
      true
    }
  }
}
