package com.nspcc.calculator

import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.github.chrisbanes.photoview.PhotoView

class ImageViewerActivity : AppCompatActivity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setContentView(R.layout.activity_image_viewer)

    val uriString = intent.getStringExtra(EXTRA_URI)
    val view: PhotoView = findViewById(R.id.photoView)

    if (uriString.isNullOrEmpty()) {
      Toast.makeText(this, R.string.native_image_error, Toast.LENGTH_LONG).show()
      finish()
      return
    }

    val uri = Uri.parse(uriString)
    view.setImageURI(uri)
    view.maximumScale = 8f
    view.mediumScale = 3f
  }

  companion object {
    const val EXTRA_URI = "image_uri"
  }
}
