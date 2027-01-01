package com.glassprint.scanner.app.presentation.webpage

import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Picture
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityWebpageBinding
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.UiFeedback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class WebpageActivity : AppCompatActivity() {

    private lateinit var binding: ActivityWebpageBinding
    private var pageLoaded = false

    // Conversion options
    private var pageW = 595f // A4 portrait at 72dpi
    private var pageH = 842f
    private var includeImages = true
    private var showPageNumbers = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityWebpageBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }

        // Software rendering is required for capturePicture() to capture the full page.
        // Hardware-accelerated layers send draw calls to the GPU, which Picture cannot record.
        binding.webView.setLayerType(View.LAYER_TYPE_SOFTWARE, null)

        binding.webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
        }

        binding.webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView, request: WebResourceRequest
            ): Boolean {
                view.loadUrl(request.url.toString())
                return true
            }

            override fun onPageFinished(view: WebView, url: String) {
                pageLoaded = true
                binding.etUrl.setText(url)
            }
        }

        binding.webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                binding.webProgress.progress = newProgress
                binding.webProgress.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
            }

            override fun onReceivedTitle(view: WebView, title: String) {
                binding.tvPageTitle.text = title
            }
        }

        setupUrlBar()
        setupOptionChips()

        binding.btnPrintWebpage.setOnClickListener {
            if (!pageLoaded) {
                UiFeedback.show(this, R.string.toast_page_loading, FeedbackKind.INFO)
                return@setOnClickListener
            }
            convertAndPreview()
        }

        binding.btnExportTxt.setOnClickListener {
            if (!pageLoaded) {
                UiFeedback.show(this, R.string.toast_page_loading, FeedbackKind.INFO)
                return@setOnClickListener
            }
            exportAsTxt()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.webView.canGoBack()) binding.webView.goBack() else finish()
            }
        })

        // Load default website
        binding.etUrl.setText("https://www.google.com")
        binding.webView.loadUrl("https://www.google.com")
    }

    // ── URL bar ──────────────────────────────────────────────────────────────

    private fun setupUrlBar() {
        binding.btnGo.setOnClickListener { navigateToTypedUrl() }
        binding.etUrl.setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_GO ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            ) {
                navigateToTypedUrl(); true
            } else false
        }
    }

    private fun navigateToTypedUrl() {
        val typed = binding.etUrl.text.toString().trim()
        if (typed.isEmpty()) {
            UiFeedback.show(this, R.string.toast_invalid_url, FeedbackKind.WARNING)
            return
        }
        val url = if (typed.contains("://")) typed else "https://$typed"
        pageLoaded = false
        binding.webView.loadUrl(url)
    }

    // ── Option chips ─────────────────────────────────────────────────────────

    private fun setupOptionChips() {
        selectPair(binding.chipPageA4, binding.chipPageLetter, true)
        selectPair(binding.chipPortrait, binding.chipLandscape, true)
        selectChip(binding.chipIncludeImages, true)
        selectChip(binding.chipPageNumbers, false)

        binding.chipPageA4.setOnClickListener { selectPair(binding.chipPageA4, binding.chipPageLetter, true); updatePageSize() }
        binding.chipPageLetter.setOnClickListener { selectPair(binding.chipPageA4, binding.chipPageLetter, false); updatePageSize() }
        binding.chipPortrait.setOnClickListener { selectPair(binding.chipPortrait, binding.chipLandscape, true); updatePageSize() }
        binding.chipLandscape.setOnClickListener { selectPair(binding.chipPortrait, binding.chipLandscape, false); updatePageSize() }
        binding.chipIncludeImages.setOnClickListener {
            includeImages = !includeImages
            selectChip(binding.chipIncludeImages, includeImages)
        }
        binding.chipPageNumbers.setOnClickListener {
            showPageNumbers = !showPageNumbers
            selectChip(binding.chipPageNumbers, showPageNumbers)
        }
        updatePageSize()
    }

    private fun selectPair(a: TextView, b: TextView, aSelected: Boolean) {
        selectChip(a, aSelected)
        selectChip(b, !aSelected)
    }

    private fun selectChip(chip: TextView, selected: Boolean) {
        chip.setBackgroundResource(if (selected) R.drawable.glass_chip_selected else R.drawable.glass_chip_unselected)
        chip.setTextColor(getColor(if (selected) R.color.white else R.color.colorTextPrimary))
    }

    private fun updatePageSize() {
        val isA4 = binding.chipPageA4.currentTextColor == getColor(R.color.white)
        val isPortrait = binding.chipPortrait.currentTextColor == getColor(R.color.white)
        val baseW = if (isA4) 595f else 612f  // A4 vs US Letter at 72dpi
        val baseH = if (isA4) 842f else 792f
        pageW = if (isPortrait) baseW else baseH
        pageH = if (isPortrait) baseH else baseW
    }

    // ── PDF conversion ───────────────────────────────────────────────────────

    private fun convertAndPreview() {
        val jobName = binding.webView.title?.takeIf { it.isNotBlank() } ?: "Webpage"

        binding.btnPrintWebpage.isEnabled = false
        binding.progressPdf.visibility = View.VISIBLE

        CoroutineScope(Dispatchers.Main).launch {
            if (!includeImages) setImagesHidden(true)

            @Suppress("DEPRECATION")
            val picture = binding.webView.capturePicture()
            val pdfFile = if (picture != null && picture.width > 0) {
                withContext(Dispatchers.Default) { try { buildPdf(picture) } catch (_: Exception) { null } }
            } else null

            if (!includeImages) setImagesHidden(false)

            binding.btnPrintWebpage.isEnabled = true
            binding.progressPdf.visibility = View.GONE
            if (pdfFile != null) {
                startActivity(com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity.createIntent(this@WebpageActivity, pdfFile, jobName))
            } else {
                UiFeedback.show(this@WebpageActivity, R.string.pdf_generation_failed, FeedbackKind.ERROR)
            }
        }
    }

    private suspend fun setImagesHidden(hidden: Boolean) = suspendCancellableCoroutine<Unit> { cont ->
        val js = "document.querySelectorAll('img').forEach(function(e){e.style.visibility='${if (hidden) "hidden" else "visible"}';});"
        binding.webView.evaluateJavascript(js) { cont.resume(Unit, onCancellation = null) }
    }

    // Splits the full-page picture across pages of the selected size/orientation.
    private fun buildPdf(picture: Picture): File {
        val scale = pageW / picture.width.coerceAtLeast(1)
        val totalH = (picture.height * scale).toInt()
        val pageCount = ((totalH + pageH - 1) / pageH).toInt().coerceAtLeast(1)
        val footerSpace = if (showPageNumbers) 18f else 0f

        val document = PdfDocument()
        for (i in 0 until pageCount) {
            val page = document.startPage(PdfDocument.PageInfo.Builder(pageW.toInt(), pageH.toInt(), i + 1).create())
            page.canvas.save()
            // Shift content up so that page i shows the correct vertical slice.
            page.canvas.translate(0f, -(i * (pageH - footerSpace)))
            page.canvas.scale(scale, scale)
            picture.draw(page.canvas)
            page.canvas.restore()

            if (showPageNumbers) {
                val paint = Paint().apply { color = Color.GRAY; textSize = 10f; textAlign = Paint.Align.CENTER }
                page.canvas.drawText("${i + 1} / $pageCount", pageW / 2f, pageH - 6f, paint)
            }
            document.finishPage(page)
        }

        val outFile = File(cacheDir, "webpage_${System.currentTimeMillis()}.pdf")
        FileOutputStream(outFile).use { document.writeTo(it) }
        document.close()
        return outFile
    }

    // ── TXT export ───────────────────────────────────────────────────────────

    private fun exportAsTxt() {
        binding.btnExportTxt.isEnabled = false
        binding.progressPdf.visibility = View.VISIBLE
        binding.webView.evaluateJavascript("document.body.innerText") { rawResult ->
            binding.btnExportTxt.isEnabled = true
            binding.progressPdf.visibility = View.GONE
            val text = rawResult.unescapeJs()
            if (text.isBlank()) {
                UiFeedback.show(this, R.string.toast_txt_export_failed, FeedbackKind.ERROR)
                return@evaluateJavascript
            }
            CoroutineScope(Dispatchers.IO).launch {
                val file = runCatching { saveTxt(text) }.getOrNull()
                withContext(Dispatchers.Main) {
                    if (file != null) {
                        shareTxt(file)
                        UiFeedback.show(this@WebpageActivity, R.string.toast_txt_exported, FeedbackKind.SUCCESS)
                    } else {
                        UiFeedback.show(this@WebpageActivity, R.string.toast_txt_export_failed, FeedbackKind.ERROR)
                    }
                }
            }
        }
    }

    /** evaluateJavascript returns a JSON-quoted string; unwrap it back to plain text. */
    private fun String.unescapeJs(): String {
        val trimmed = trim().removeSurrounding("\"")
        return trimmed.replace("\\n", "\n").replace("\\t", "\t").replace("\\\"", "\"").replace("\\\\", "\\")
    }

    private fun saveTxt(text: String): File {
        val jobName = binding.webView.title?.takeIf { it.isNotBlank() } ?: "Webpage"
        val dir = File(filesDir, "scanned_pdfs").also { it.mkdirs() }
        val file = File(dir, "${jobName.filter { it.isLetterOrDigit() || it == ' ' }.trim()}_${System.currentTimeMillis()}.txt")
        file.writeText(text)
        return file
    }

    private fun shareTxt(file: File) {
        val uri = FileProvider.getUriForFile(this, "$packageName.provider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(shareIntent, binding.webView.title))
    }
}
