package com.glassprint.scanner.app.presentation.printer

import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.appcompat.app.AppCompatActivity
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.presentation.print.PrintSheet
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.UiFeedback
import java.io.File
import java.io.FileOutputStream

/**
 * Single entry point for printing a PDF. Opens the print sheet (printer, options, progress,
 * result); the Android system print dialog stays available as a fallback from the sheet.
 */
object PrintCoordinator {

    fun print(activity: AppCompatActivity, pdfFile: File, jobName: String) {
        if (!pdfFile.exists()) {
            UiFeedback.show(activity, R.string.toast_no_pdf_available, FeedbackKind.WARNING)
            return
        }
        PrintSheet.show(activity, pdfFile, jobName)
    }

    fun printWithSystem(activity: AppCompatActivity, file: File, jobName: String) {
        val printManager = activity.getSystemService(PrintManager::class.java)
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttr: PrintAttributes?, newAttr: PrintAttributes,
                cancel: CancellationSignal?, callback: LayoutResultCallback, extras: Bundle?
            ) {
                if (cancel?.isCanceled == true) { callback.onLayoutCancelled(); return }
                callback.onLayoutFinished(
                    PrintDocumentInfo.Builder("$jobName.pdf")
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                        .build(),
                    true
                )
            }

            override fun onWrite(
                pages: Array<out PageRange>, dest: ParcelFileDescriptor,
                cancel: CancellationSignal?, callback: WriteResultCallback
            ) {
                try {
                    file.inputStream().use { input ->
                        FileOutputStream(dest.fileDescriptor).use { input.copyTo(it) }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(
            jobName, adapter,
            PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setResolution(PrintAttributes.Resolution("res", "res", 300, 300))
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .build()
        )
    }
}
