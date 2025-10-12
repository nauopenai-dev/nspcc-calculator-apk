package com.nspcc.calculator

import android.content.Intent
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.ValueCallback
import android.webkit.WebView
import android.widget.Toast
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID

class JsBridge(
  private val activity: MainActivity,
  private val webView: WebView,
  private val cache: FileCache,
  private val firestore: FirebaseFirestore,
  private val storage: FirebaseStorage
) {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private var adminPin: String? = null

  private val filesBridge = FilesBridge()
  private val adminBridge = AdminBridge()
  private val authBridge = AuthBridge()

  @get:JavascriptInterface
  val files: FilesBridge
    get() = filesBridge

  @get:JavascriptInterface
  val admin: AdminBridge
    get() = adminBridge

  @get:JavascriptInterface
  val auth: AuthBridge
    get() = authBridge

  @JavascriptInterface
  fun configure(json: String) {
    runCatching {
      val obj = JSONObject(json)
      adminPin = obj.optString("adminPin", adminPin)
    }
  }

  inner class FilesBridge {
    @JavascriptInterface
    fun open(payloadJson: String) {
      scope.launch {
        runCatching {
          val payload = JSONObject(payloadJson)
          val sectionId = payload.optString("sectionId")
          val fileId = payload.optString("fileId")
          val mime = payload.optString("mime")
          val url = payload.optString("url")
          val derived = payload.optString("derivedPdfUrl", null)
          val version = payload.optInt("version", 1)
          if (sectionId.isBlank() || fileId.isBlank() || url.isBlank()) return@runCatching

          when {
            mime.contains("pdf", ignoreCase = true) || (!derived.isNullOrEmpty() && mime.startsWith("application/ms")) -> {
              val source = derived?.takeIf { it.isNotBlank() } ?: url
              openPdf(sectionId, fileId, version, source)
            }
            mime.startsWith("image/") -> openImage(sectionId, fileId, version, url, mime)
            mime.contains("msword") || mime.contains("wordprocessingml") -> openDocument(sectionId, fileId, version, url, mime)
            else -> openGeneric(sectionId, fileId, version, url, mime)
          }
        }.onFailure {
          Toast.makeText(activity, R.string.native_pdf_error, Toast.LENGTH_LONG).show()
        }
      }
    }

    private suspend fun resolveFile(
      sectionId: String,
      fileId: String,
      version: Int,
      url: String,
      extension: String
    ): File = cache.getOrDownload(sectionId, fileId, version, url, extension)

    private fun openPdf(sectionId: String, fileId: String, version: Int, url: String) {
      scope.launch {
        val file = resolveFile(sectionId, fileId, version, url, "pdf")
        val intent = Intent(activity, PdfActivity::class.java).apply {
          putExtra(PdfActivity.EXTRA_FILE_PATH, file.absolutePath)
        }
        runCatching { activity.startActivity(intent) }
      }
    }

    private fun openImage(sectionId: String, fileId: String, version: Int, url: String, mime: String) {
      scope.launch {
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "jpg"
        val file = resolveFile(sectionId, fileId, version, url, extension)
        val uri = cache.toContentUri(file)
        val intent = Intent(activity, ImageViewerActivity::class.java).apply {
          putExtra(ImageViewerActivity.EXTRA_URI, uri.toString())
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { activity.startActivity(intent) }
      }
    }

    private fun openDocument(sectionId: String, fileId: String, version: Int, url: String, mime: String) {
      scope.launch {
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "doc"
        val file = resolveFile(sectionId, fileId, version, url, extension)
        val uri = cache.toContentUri(file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
          setDataAndType(uri, mime)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
          activity.startActivity(Intent.createChooser(intent, activity.getString(R.string.native_file_picker_title)))
        }.onFailure {
          Toast.makeText(activity, R.string.native_pdf_error, Toast.LENGTH_LONG).show()
        }
      }
    }

    private fun openGeneric(sectionId: String, fileId: String, version: Int, url: String, mime: String) {
      scope.launch {
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"
        val file = resolveFile(sectionId, fileId, version, url, extension)
        val uri = cache.toContentUri(file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
          setDataAndType(uri, mime.ifBlank { "*/*" })
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
          activity.startActivity(Intent.createChooser(intent, activity.getString(R.string.native_file_picker_title)))
        }.onFailure {
          Toast.makeText(activity, R.string.native_pdf_error, Toast.LENGTH_LONG).show()
        }
      }
    }
  }

  inner class AdminBridge {
    @JavascriptInterface
    fun upload(sectionId: String, title: String, summary: String, accept: String) {
      scope.launch {
        val uri = pickFileFromUser(accept) ?: return@launch
        val mime = activity.contentResolver.getType(uri) ?: "application/octet-stream"
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"
        val fileId = UUID.randomUUID().toString()
        val storageRef = storage.reference.child("uploads/$sectionId/$fileId/source.$ext")
        val bytes = readBytes(uri)
        if (bytes.isEmpty()) {
          Toast.makeText(activity, R.string.native_pdf_error, Toast.LENGTH_LONG).show()
          return@launch
        }
        storageRef.putBytes(bytes).await()
        val downloadUrl = storageRef.downloadUrl.await().toString()

        val doc = firestore.collection("sections").document(sectionId)
        val fileDoc = doc.collection("files").document(fileId)
        val payload = mapOf(
          "title" to title,
          "summary" to summary,
          "mime" to mime,
          "url" to downloadUrl,
          "size" to bytes.size,
          "createdAt" to Timestamp.now(),
          "version" to 1
        )
        fileDoc.set(payload).await()

        val result = JSONObject(payload + mapOf("id" to fileId, "sectionId" to sectionId)).toString()
        val script = buildString {
          append("window.__nativeUploadCompleted && window.__nativeUploadCompleted(JSON.parse(")
          append(JSONObject.quote(result))
          append("));")
        }
        sendToWeb(script)
      }
    }

    private suspend fun pickFileFromUser(accept: String): Uri? {
      val deferred = CompletableDeferred<Uri?>()
      withContext(Dispatchers.Main) {
        activity.openSystemFileChooser(accept, ValueCallback { uris ->
          deferred.complete(uris?.firstOrNull())
        })
      }
      return deferred.await()
    }

    private suspend fun readBytes(uri: Uri): ByteArray = withContext(Dispatchers.IO) {
      activity.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
    }
  }

  inner class AuthBridge {
    @JavascriptInterface
    fun login(pin: String): Boolean {
      val expected = adminPin
      return expected.isNullOrEmpty() || expected == pin
    }
  }

  private fun sendToWeb(script: String) {
    webView.post { webView.evaluateJavascript(script, null) }
  }
}
