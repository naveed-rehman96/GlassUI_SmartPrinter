package com.glassprint.scanner.app.presentation.calendar

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.glassprint.scanner.app.BuildConfig
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityCalendarCustomizeBinding
import com.glassprint.scanner.app.util.LocaleHelper
import com.glassprint.scanner.app.util.showSavePdfDialog
import java.text.DateFormatSymbols
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CalendarCustomizeActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_DESIGN = "extra_design"
        const val EXTRA_MONTH  = "extra_month"
        const val EXTRA_YEAR   = "extra_year"
    }

    private lateinit var binding: ActivityCalendarCustomizeBinding

    private lateinit var design: CalendarDesign
    private var month = 6
    private var year  = 2026
    private var photoBitmap: Bitmap? = null

    private val pickPhoto = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri ?: return@registerForActivityResult
        loadPhoto(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCalendarCustomizeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        design = CalendarDesign.valueOf(
            intent.getStringExtra(EXTRA_DESIGN) ?: CalendarDesign.CLASSIC.name
        )
        month = intent.getIntExtra(EXTRA_MONTH, 6)
        year  = intent.getIntExtra(EXTRA_YEAR, 2026)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.apply {
            title = getString(R.string.cal_title_format, getString(design.labelRes), monthName(month), year)
            setDisplayHomeAsUpEnabled(true)
        }
        binding.toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }

        refreshPreview()

        binding.btnChangePhoto.setOnClickListener {
            selectPhotos()

        }

        binding.btnGeneratePdf.setOnClickListener {
            generateAndPreview()
        }
        binding.btnPrint.setOnClickListener {
            generateAndPreview()
        }
    }

    private fun selectPhotos(){
        pickPhoto.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    private fun loadPhoto(uri: Uri) {
        binding.progressPreview.visibility = View.VISIBLE
        CoroutineScope(Dispatchers.IO).launch {
            val bm = try {
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            } catch (_: Exception) { null }
            withContext(Dispatchers.Main) {
                photoBitmap = bm
                refreshPreview()
            }
        }
    }

    private fun refreshPreview() {
        binding.progressPreview.visibility = View.VISIBLE
        val displayW = resources.displayMetrics.widthPixels -
                (resources.displayMetrics.density * 32).toInt()
        CoroutineScope(Dispatchers.IO).launch {
            val bm = CalendarRenderer.previewBitmap(design, month, year, photoBitmap, displayW)
            withContext(Dispatchers.Main) {
                binding.ivPreview.setImageBitmap(bm)
                binding.progressPreview.visibility = View.GONE
            }
        }
    }

    private fun generateAndPreview() {
        binding.btnGeneratePdf.isEnabled = false
        binding.btnPrint.isEnabled = false
        binding.progressPreview.visibility = View.VISIBLE
        CoroutineScope(Dispatchers.IO).launch {
            val pdfFile = try {
                CalendarRenderer.generatePdf(
                    this@CalendarCustomizeActivity, design, month, year, photoBitmap
                )
            } catch (_: Exception) { null }
            withContext(Dispatchers.Main) {
                binding.progressPreview.visibility = View.GONE
                binding.btnGeneratePdf.isEnabled = true
                binding.btnPrint.isEnabled = true
                if (pdfFile != null) {
                    val jobName = getString(R.string.cal_pdf_title_format, getString(design.labelRes), monthName(month), year)
                    startActivity(com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity.createIntent(this@CalendarCustomizeActivity, pdfFile, jobName))
                }
            }
        }
    }

    private fun monthName(m: Int): String =
        DateFormatSymbols.getInstance().months.getOrElse(m - 1) { "" }
}
