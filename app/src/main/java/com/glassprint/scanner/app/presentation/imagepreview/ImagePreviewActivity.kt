package com.glassprint.scanner.app.presentation.imagepreview

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityImagePreviewBinding
import com.glassprint.scanner.app.presentation.collage.CollageConfig
import com.glassprint.scanner.app.presentation.collage.CollageEditorHelper
import com.glassprint.scanner.app.presentation.printer.PrintCoordinator
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.ScreenUtil
import com.glassprint.scanner.app.util.ui.UiFeedback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Generic "image result" screen for image-producing features (Collage, Crop, …) that
 * don't need the PDF-specific PdfPreviewActivity. Mirrors its bottom bar: Save (50%) +
 * Share (50%), Print (full width) — and is the natural home for future per-image editing.
 */
class ImagePreviewActivity : AppCompatActivity() {

    private lateinit var binding: ActivityImagePreviewBinding
    private var imageFile: File? = null
    private var jobName: String = "Image"
    private var collageUris: List<Uri> = emptyList()
    private lateinit var collageConfig: CollageConfig

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ScreenUtil.applyOrientationPolicy(this)
        binding = ActivityImagePreviewBinding.inflate(layoutInflater)
        setContentView(binding.root)

        jobName = intent.getStringExtra(EXTRA_TITLE) ?: "Image"
        val path = intent.getStringExtra(EXTRA_IMAGE_PATH)
        val file = path?.let { File(it) }
        @Suppress("DEPRECATION")
        collageUris = intent.getParcelableArrayListExtra<Uri>(EXTRA_COLLAGE_URIS).orEmpty()
        collageConfig = CollageConfig.fromIntent(intent)

        if (collageUris.size >= 2) {
            binding.btnEditImage.visibility = View.VISIBLE
            binding.btnEditImage.setOnClickListener { openCollageEditor() }
        }

        binding.btnBack.setOnClickListener { finish() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finish()
            }
        })

        binding.btnSaveImage.setOnClickListener {
            saveToPictures()
        }
        
        binding.btnShareImage.setOnClickListener {
            shareImage()
        }
        
        binding.btnPrintImage.setOnClickListener {
            printImage()
        }

        if (file != null && file.exists()) {
            imageFile = file
            binding.ivPreview.setImageBitmap(BitmapFactory.decodeFile(file.absolutePath))
        } else {
            UiFeedback.show(this, R.string.toast_image_save_failed, FeedbackKind.ERROR)
            finish()
        }
        
    }

    private fun openCollageEditor() {
        CollageEditorHelper.showEditDialog(
            activity = this,
            config = collageConfig,
            showManagePhotos = true,
            onManagePhotos = {
                setResult(RESULT_OK, Intent().apply {
                    collageConfig.putInto(this)
                    putExtra(EXTRA_ENABLE_SWAP, true)
                })
                finish()
            },
            onApplied = { updated ->
                binding.progressLoading.visibility = View.VISIBLE
                lifecycleScope.launch {
                    val newFile = withContext(Dispatchers.IO) {
                        runCatching { CollageEditorHelper.buildCollageImage(this@ImagePreviewActivity, collageUris, updated) }.getOrNull()
                    }
                    binding.progressLoading.visibility = View.GONE
                    if (newFile != null && newFile.exists()) {
                        imageFile = newFile
                        binding.ivPreview.setImageBitmap(BitmapFactory.decodeFile(newFile.absolutePath))
                        setResult(RESULT_OK, Intent().apply { updated.putInto(this) })
                    } else {
                        UiFeedback.show(this@ImagePreviewActivity, R.string.pdf_generation_failed, FeedbackKind.ERROR)
                    }
                }
            }
        )
    }

    private fun saveToPictures() {
        val file = imageFile ?: return
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { copyToPictures(file) }.isSuccess }
            UiFeedback.show(
                this@ImagePreviewActivity,
                if (ok) R.string.toast_image_saved else R.string.toast_image_save_failed,
                if (ok) FeedbackKind.SUCCESS else FeedbackKind.ERROR
            )
        }
    }

    private fun copyToPictures(file: File) {
        val displayName = "${file.nameWithoutExtension}.jpg"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES)
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create gallery entry")
            contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                ?: throw IllegalStateException("Could not open output stream")
        } else {
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            dir.mkdirs()
            FileOutputStream(File(dir, displayName)).use { out -> file.inputStream().use { it.copyTo(out) } }
        }
    }

    private fun shareImage() {
        val file = imageFile ?: return
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.provider", file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, jobName))
        } catch (e: Exception) {
            UiFeedback.show(this, R.string.toast_image_share_failed, FeedbackKind.ERROR)
        }
    }

    /** Wraps the image in a single-page A4 PDF behind the scenes and hands it to PrintCoordinator. */
    private fun printImage() {
        val file = imageFile ?: return
        binding.progressLoading.visibility = View.VISIBLE
        lifecycleScope.launch {
            val pdf = withContext(Dispatchers.IO) { runCatching { writeA4Pdf(file) }.getOrNull() }
            binding.progressLoading.visibility = View.GONE
            if (pdf != null) {
                PrintCoordinator.print(this@ImagePreviewActivity, pdf, jobName)
            } else {
                UiFeedback.show(this@ImagePreviewActivity, R.string.pdf_generation_failed, FeedbackKind.ERROR)
            }
        }
    }

    private fun writeA4Pdf(file: File): File {
        val bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: throw IllegalStateException("Bad image")
        val pageW = 595
        val pageH = 842
        val scale = minOf(pageW.toFloat() / bitmap.width, pageH.toFloat() / bitmap.height)
        val w = bitmap.width * scale
        val h = bitmap.height * scale
        val left = (pageW - w) / 2f
        val top = (pageH - h) / 2f
        val doc = PdfDocument()
        try {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
            page.canvas.drawBitmap(bitmap, null, android.graphics.RectF(left, top, left + w, top + h), null)
            doc.finishPage(page)
            val dir = File(cacheDir, "image_print").also { it.mkdirs() }
            val out = File(dir, "print_${System.currentTimeMillis()}.pdf")
            FileOutputStream(out).use { doc.writeTo(it) }
            return out
        } finally {
            doc.close()
        }
    }

    companion object {
        private const val EXTRA_IMAGE_PATH = "extra_image_path"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_COLLAGE_URIS = "extra_collage_uris"
        const val EXTRA_ENABLE_SWAP = "extra_enable_swap"

        fun createIntent(context: Context, imageFile: File, title: String = "Image"): Intent =
            Intent(context, ImagePreviewActivity::class.java).apply {
                putExtra(EXTRA_IMAGE_PATH, imageFile.absolutePath)
                putExtra(EXTRA_TITLE, title)
            }

        fun createCollageIntent(
            context: Context,
            imageFile: File,
            title: String = "Collage",
            uris: List<Uri>,
            config: CollageConfig
        ): Intent = Intent(context, ImagePreviewActivity::class.java).apply {
            putExtra(EXTRA_IMAGE_PATH, imageFile.absolutePath)
            putExtra(EXTRA_TITLE, title)
            putParcelableArrayListExtra(EXTRA_COLLAGE_URIS, ArrayList(uris))
            config.putInto(this)
        }
    }
}
