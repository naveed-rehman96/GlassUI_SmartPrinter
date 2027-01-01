package com.glassprint.scanner.app.presentation.photos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File

class PhotosViewModel : ViewModel() {

    sealed class PdfState {
        object Idle : PdfState()
        object Converting : PdfState()
        data class Ready(val file: File) : PdfState()
        data class Failed(val error: Throwable) : PdfState()
    }

    private val _images = MutableLiveData<List<Uri>>(emptyList())
    val images: LiveData<List<Uri>> = _images

    private val _pdfState = MutableLiveData<PdfState>(PdfState.Idle)
    val pdfState: LiveData<PdfState> = _pdfState

    fun addImages(uris: List<Uri>) {
        val updated = _images.value.orEmpty().toMutableList().also { it.addAll(uris) }
        _images.value = updated
    }

    fun removeImage(index: Int) {
        val updated = _images.value.orEmpty().toMutableList()
        if (index in updated.indices) {
            updated.removeAt(index)
            _images.value = updated
        }
    }

    fun convertToPdf(context: Context) {
        val uris = _images.value.orEmpty()
        if (uris.isEmpty()) return

        _pdfState.value = PdfState.Converting

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val file = buildPdf(context.applicationContext, uris)
                _pdfState.postValue(PdfState.Ready(file))
            } catch (e: Exception) {
                _pdfState.postValue(PdfState.Failed(e))
            }
        }
    }

    fun resetPdfState() {
        _pdfState.value = PdfState.Idle
    }

    private fun buildPdf(context: Context, uris: List<Uri>): File {
        PDFBoxResourceLoader.init(context)
        val document = PDDocument()

        try {
            for (uri in uris) {
                val bitmap = loadScaledBitmap(context, uri) ?: continue

                val baos = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, baos)
                bitmap.recycle()

                val pdImage = PDImageXObject.createFromByteArray(document, baos.toByteArray(), "img")

                val pageSize = PDRectangle.A4
                val scale = minOf(pageSize.width / pdImage.width, pageSize.height / pdImage.height)
                val w = pdImage.width * scale
                val h = pdImage.height * scale
                val x = (pageSize.width - w) / 2f
                val y = (pageSize.height - h) / 2f

                val page = PDPage(pageSize)
                document.addPage(page)

                PDPageContentStream(document, page).use { cs ->
                    cs.drawImage(pdImage, x, y, w, h)
                }
            }

            val dir = File(context.filesDir, "scanned_pdfs").also { it.mkdirs() }
            val output = File(dir, "Photos_${System.currentTimeMillis()}.pdf")
            document.save(output)
            return output
        } finally {
            document.close()
        }
    }

    private fun loadScaledBitmap(context: Context, uri: Uri, maxDim: Int = 1920): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }

        var sampleSize = 1
        while (boundsOpts.outWidth / sampleSize > maxDim || boundsOpts.outHeight / sampleSize > maxDim) {
            sampleSize *= 2
        }

        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply {
                inSampleSize = sampleSize
            })
        }
    }
}
