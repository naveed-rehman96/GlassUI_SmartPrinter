package com.glassprint.scanner.app.presentation.printables

import com.glassprint.scanner.app.util.ui.ScreenUtil
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.glassprint.scanner.app.BuildConfig
import com.glassprint.scanner.app.databinding.ActivityPrintablePreviewBinding
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import androidx.lifecycle.lifecycleScope
import com.glassprint.scanner.app.presentation.printer.PrintCoordinator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

class PrintablePreviewActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPrintablePreviewBinding
    private var imageUrl: String? = null
    private var currentBitmap: Bitmap? = null

    companion object {
        private const val EXTRA_IMAGE_URL = "extra_image_url"

        fun createIntent(context: Context, url: String): Intent {
            return Intent(context, PrintablePreviewActivity::class.java).apply {
                putExtra(EXTRA_IMAGE_URL, url)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ScreenUtil.applyOrientationPolicy(this)
        binding = ActivityPrintablePreviewBinding.inflate(layoutInflater)
        setContentView(binding.root)

        imageUrl = intent.getStringExtra(EXTRA_IMAGE_URL)

        binding.btnBack.setOnClickListener { finish() }
        
        binding.btnShare.setOnClickListener { shareImage() }
        binding.btnDownload.setOnClickListener { downloadImage() }
        binding.btnPrint.setOnClickListener { printImage() }

        loadImage()

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finish()
            }
        })
    }

    private fun loadImage() {
        val url = imageUrl ?: return
        binding.progressBar.visibility = View.VISIBLE
        
        Glide.with(this)
            .asBitmap()
            .load(url)
            .into(object : CustomTarget<Bitmap>() {
                override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                    binding.progressBar.visibility = View.GONE
                    currentBitmap = resource
                    binding.ivPreview.setImageBitmap(resource)
                }

                override fun onLoadCleared(placeholder: Drawable?) {
                    currentBitmap = null
                }

                override fun onLoadFailed(errorDrawable: Drawable?) {
                    binding.progressBar.visibility = View.GONE
                    UiFeedback.show(this@PrintablePreviewActivity, R.string.msg_image_load_failed, FeedbackKind.ERROR)
                }
            })
    }

    private fun shareImage() {
        val bitmap = currentBitmap ?: return
        try {
            val cachePath = File(cacheDir, "images")
            cachePath.mkdirs()
            val file = File(cachePath, "shared_image.png")
            val stream = FileOutputStream(file)
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            stream.close()

            val contentUri = FileProvider.getUriForFile(this, "${packageName}.provider", file)

            if (contentUri != null) {
                val shareIntent = Intent().apply {
                    action = Intent.ACTION_SEND
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    setDataAndType(contentUri, contentResolver.getType(contentUri))
                    putExtra(Intent.EXTRA_STREAM, contentUri)
                    type = "image/png"
                }
                startActivity(Intent.createChooser(shareIntent, getString(R.string.chooser_share_image)))
            }
        } catch (e: Exception) {
            e.printStackTrace()
            UiFeedback.show(this, R.string.msg_image_share_failed, FeedbackKind.ERROR)
        }
    }

    private fun downloadImage() {
        val bitmap = currentBitmap ?: return
        val filename = "printable_${System.currentTimeMillis()}.png"
        val fos: OutputStream?

        try {
            fos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val contentValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
                    put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES)
                }
                val imageUri: Uri? = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
                imageUri?.let { contentResolver.openOutputStream(it) }
            } else {
                val imagesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                val image = File(imagesDir, filename)
                FileOutputStream(image)
            }

            fos?.use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                UiFeedback.show(this, R.string.msg_saved_gallery, FeedbackKind.SUCCESS)
            }
        } catch (e: Exception) {
            e.printStackTrace()
            UiFeedback.show(this, R.string.msg_image_save_failed, FeedbackKind.ERROR)
        }
    }

    private fun printImage() {
        val bitmap = currentBitmap ?: return
        val jobName = "${getString(com.glassprint.scanner.app.R.string.app_name)} Document"
        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching { writeA4Pdf(bitmap) }.getOrNull()
            }
            if (file != null) {
                PrintCoordinator.print(this@PrintablePreviewActivity, file, jobName)
            } else {
                UiFeedback.show(this@PrintablePreviewActivity, getString(com.glassprint.scanner.app.R.string.pdf_generation_failed), FeedbackKind.ERROR)
            }
        }
    }

    /** Fits the bitmap onto a single A4 page (595x842 pt), centred, keeping its aspect ratio. */
    private fun writeA4Pdf(bitmap: Bitmap): File {
        val pageW = 595
        val pageH = 842
        val scale = minOf(pageW.toFloat() / bitmap.width, pageH.toFloat() / bitmap.height)
        val w = bitmap.width * scale
        val h = bitmap.height * scale
        val left = (pageW - w) / 2f
        val top = (pageH - h) / 2f
        val doc = android.graphics.pdf.PdfDocument()
        try {
            val page = doc.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
            page.canvas.drawBitmap(bitmap, null, android.graphics.RectF(left, top, left + w, top + h), null)
            doc.finishPage(page)
            val dir = File(filesDir, "scanned_pdfs").also { it.mkdirs() }
            // One file per printable: printing it again replaces the previous copy instead of adding another.
            val out = File(dir, "printable_${(imageUrl ?: "image").hashCode().toUInt().toString(16)}.pdf")
            FileOutputStream(out).use { doc.writeTo(it) }
            return out
        } finally {
            doc.close()
        }
    }
}
