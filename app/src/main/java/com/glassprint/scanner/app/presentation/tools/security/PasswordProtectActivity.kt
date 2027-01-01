package com.glassprint.scanner.app.presentation.tools.security

import com.glassprint.scanner.app.util.ui.AppProgress
import com.glassprint.scanner.app.util.toUserMessage
import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.glassprint.scanner.app.BuildConfig
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityPasswordProtectBinding
import com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity
import com.glassprint.scanner.app.presentation.tools.common.PdfToolsHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class PasswordProtectActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPasswordProtectBinding
    private var selectedFile: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPasswordProtectBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnBack.setOnClickListener { finish() }
        binding.btnSelectPdf.setOnClickListener { pickPdf() }
        binding.btnProtect.setOnClickListener {
            protect()

        }

    }

    private fun pickPdf() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "application/pdf"
        }, 101)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 101 && resultCode == RESULT_OK) {
            data?.data?.let { uri ->
                selectedFile = uriToFile(uri)
                val name = getFileName(uri)
                binding.tvSelectedPdf.text = name
                binding.tvSelectedPdf.visibility = View.VISIBLE
            }
        }
    }

    private fun protect() {
        val file = selectedFile ?: run { UiFeedback.show(this, R.string.toast_select_pdf_first, FeedbackKind.WARNING); return }
        val pwd = binding.etPassword.text.toString()
        val confirm = binding.etConfirmPassword.text.toString()
        if (pwd.isEmpty()) { UiFeedback.show(this, R.string.toast_enter_password_hint, FeedbackKind.WARNING); return }
        if (pwd != confirm) { UiFeedback.show(this, R.string.toast_passwords_not_match, FeedbackKind.INFO); return }

        val dialog = AppProgress.create(this, R.string.dialog_protecting_pdf)
        dialog.show()
        lifecycleScope.launch {
            try {
                val outName = "Protected_${System.currentTimeMillis()}.pdf"
                val out = withContext(Dispatchers.IO) { PdfToolsHelper.passwordProtect(this@PasswordProtectActivity, file, pwd, outName) }
                dialog.dismiss()
                showRenameAndFinish(out, file)
            } catch (e: Exception) {
                dialog.dismiss()
                UiFeedback.show(this@PasswordProtectActivity, e.toUserMessage(this@PasswordProtectActivity), FeedbackKind.ERROR, long = true)
            }
        }
    }

    private fun showRenameAndFinish(protectedFile: File, previewSourceFile: File) {
        val view = layoutInflater.inflate(R.layout.dialog_rename_file, null)
        val et = view.findViewById<android.widget.EditText>(R.id.et_file_name)
        et.setText(protectedFile.nameWithoutExtension)
        et.setSelection(protectedFile.nameWithoutExtension.length)
        val dlg = AlertDialog.Builder(this).setView(view).setCancelable(false).create()
        view.findViewById<android.widget.Button>(R.id.btn_dismiss).setOnClickListener {
            dlg.dismiss()
            startActivity(
                PdfPreviewActivity.createIntent(
                    context = this,
                    pdfFile = previewSourceFile,
                    jobName = protectedFile.nameWithoutExtension,
                    exportFilePath = protectedFile.absolutePath
                )
            )
            finish()
        }
        view.findViewById<android.widget.Button>(R.id.btn_rename).setOnClickListener {
            val n = et.text.toString().trim()
            val finalFile = if (n.isNotEmpty()) {
                val r = File(protectedFile.parent, "$n.pdf")
                if (protectedFile.renameTo(r)) r else protectedFile
            } else {
                protectedFile
            }
            dlg.dismiss()
            startActivity(
                PdfPreviewActivity.createIntent(
                    context = this,
                    pdfFile = previewSourceFile,
                    jobName = finalFile.nameWithoutExtension,
                    exportFilePath = finalFile.absolutePath
                )
            )
            finish()
        }
        dlg.show()
    }

    private fun getFileName(uri: Uri): String {
        var name = "document.pdf"
        contentResolver.query(uri, null, null, null, null)?.use {
            val idx = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (it.moveToFirst() && idx >= 0) name = it.getString(idx)
        }
        return name
    }

    private fun uriToFile(uri: Uri): File {
        val tmp = File(cacheDir, "protect_${System.currentTimeMillis()}.pdf")
        contentResolver.openInputStream(uri)?.use { FileOutputStream(tmp).use { o -> it.copyTo(o) } }
        return tmp
    }
}
