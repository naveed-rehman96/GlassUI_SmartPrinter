package com.glassprint.scanner.app.presentation.tools.sign

import com.glassprint.scanner.app.presentation.pdfedit.PdfEditorActivity
import com.glassprint.scanner.app.presentation.tools.common.PdfEditorLauncherActivity

/** Sign PDF card: pick a PDF, then draw / import a signature and place it on any page in the PDF editor. */
class SignPdfActivity : PdfEditorLauncherActivity(PdfEditorActivity.ACTION_SIGN, "Signed")
