package com.glassprint.scanner.app.presentation.tools.common

import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.presentation.pdfedit.PdfEditorActivity
import com.glassprint.scanner.app.util.toUserMessage
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.UiFeedback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Tools-card entry that asks for a PDF and hands it to the PDF editor with a starting action,
 * so Sign PDF and Watermark share the editor's page viewer, undo / redo and save flow.
 */
abstract class PdfEditorLauncherActivity(
    private val editorAction: String,
    private val resultType: String
) : AppCompatActivity() {

    private val pickPdf = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) finish() else openEditor(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) pickPdf.launch(arrayOf("application/pdf"))
    }

    private fun openEditor(uri: Uri) {
        lifecycleScope.launch {
            try {
                val copy = withContext(Dispatchers.IO) {
                    File(cacheDir, "tool_input_${System.currentTimeMillis()}.pdf").also { f ->
                        contentResolver.openInputStream(uri)?.use { input -> f.outputStream().use { input.copyTo(it) } }
                            ?: throw IllegalStateException("Unreadable PDF")
                    }
                }
                startActivity(PdfEditorActivity.createToolIntent(this@PdfEditorLauncherActivity, copy, editorAction, resultType))
            } catch (e: Exception) {
                UiFeedback.show(this@PdfEditorLauncherActivity, e.toUserMessage(this@PdfEditorLauncherActivity), FeedbackKind.ERROR, long = true)
            }
            finish()
        }
    }
}
