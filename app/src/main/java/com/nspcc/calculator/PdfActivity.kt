package com.nspcc.calculator

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.github.barteksc.pdfviewer.PDFView
import java.io.File

class PdfActivity : AppCompatActivity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setContentView(R.layout.activity_pdf)

    val path = intent.getStringExtra(EXTRA_FILE_PATH)
    val pdfView: PDFView = findViewById(R.id.pdfView)

    if (path.isNullOrEmpty()) {
      Toast.makeText(this, R.string.native_pdf_error, Toast.LENGTH_LONG).show()
      finish()
      return
    }

    val file = File(path)
    if (!file.exists()) {
      Toast.makeText(this, R.string.native_pdf_error, Toast.LENGTH_LONG).show()
      finish()
      return
    }

    pdfView.fromFile(file)
      .enableSwipe(true)
      .swipeHorizontal(false)
      .enableDoubletap(true)
      .load()
  }

  companion object {
    const val EXTRA_FILE_PATH = "pdf_path"
  }
}
