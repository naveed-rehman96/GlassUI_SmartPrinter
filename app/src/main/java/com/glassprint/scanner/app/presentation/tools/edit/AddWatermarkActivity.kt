package com.glassprint.scanner.app.presentation.tools.edit

import com.glassprint.scanner.app.presentation.pdfedit.PdfEditorActivity
import com.glassprint.scanner.app.presentation.tools.common.PdfEditorLauncherActivity

/** Watermark card: pick a PDF, then style and place the watermark inside the PDF editor. */
class AddWatermarkActivity : PdfEditorLauncherActivity(PdfEditorActivity.ACTION_WATERMARK, "Watermark")
