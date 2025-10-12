package com.nspcc.calculator

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.URL

class FileCache(private val context: Context) {

  private val cacheDir: File = File(context.filesDir, "filesCache").apply { mkdirs() }

  suspend fun getOrDownload(sectionId: String, fileId: String, version: Int, sourceUrl: String, extension: String): File {
    val target = File(cacheDir, "$sectionId/$fileId/v$version.$extension")
    if (target.exists()) return target
    return withContext(Dispatchers.IO) {
      target.parentFile?.mkdirs()
      URL(sourceUrl).openStream().use { input ->
        FileOutputStream(target).use { output ->
          input.copyTo(output)
        }
      }
      target
    }
  }

  suspend fun cacheSizeBytes(): Long = withContext(Dispatchers.IO) {
    cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
  }

  suspend fun clear() = withContext(Dispatchers.IO) {
    cacheDir.deleteRecursively()
    cacheDir.mkdirs()
  }

  fun toContentUri(file: File): Uri = androidx.core.content.FileProvider.getUriForFile(
    context,
    context.packageName + ".provider",
    file
  )
}
