package com.glassprint.scanner.app.util

import android.widget.Button
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity
import java.io.File

/**
 * Shows dialog_rename_file, saves the finished PDF to filesDir/scanned_pdfs/,
 * then opens PdfPreviewActivity. Deletes the temp file on dismiss.
 */
fun AppCompatActivity.showSavePdfDialog(tempFile: File, defaultName: String) {
    val view = layoutInflater.inflate(R.layout.dialog_rename_file, null)
    val et = view.findViewById<EditText>(R.id.et_file_name)
    et.setText(defaultName)
    et.setSelection(defaultName.length)
    val dlg = AlertDialog.Builder(this).setView(view).setCancelable(false).create()
    view.findViewById<Button>(R.id.btn_dismiss).setOnClickListener {
        tempFile.delete()
        dlg.dismiss()
    }
    view.findViewById<Button>(R.id.btn_rename).setOnClickListener {
        val name = et.text.toString().trim().ifEmpty { defaultName }
        val dir = File(filesDir, "scanned_pdfs").also { it.mkdirs() }
        val dest = File(dir, "$name.pdf")
        if (!tempFile.renameTo(dest)) {
            tempFile.copyTo(dest, overwrite = true)
            tempFile.delete()
        }
        dlg.dismiss()
        startActivity(PdfPreviewActivity.createIntent(this, dest, name))
    }
    dlg.show()
}
