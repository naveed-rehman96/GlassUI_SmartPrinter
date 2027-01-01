package com.glassprint.scanner.app.presentation.photos

import com.glassprint.scanner.app.util.toUserMessage
import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import com.glassprint.scanner.app.BuildConfig
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityPhotosBinding
import com.glassprint.scanner.app.presentation.main.MainActivity
import com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PhotosActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_CAMERA_URI = "extra_camera_uri"
    }

    private lateinit var binding: ActivityPhotosBinding
    private val viewModel: PhotosViewModel by viewModels()
    private lateinit var adapter: PhotoGridAdapter

    private val pickImages = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.addImages(uris)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPhotosBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adapter = PhotoGridAdapter { index -> viewModel.removeImage(index) }
        binding.rvPhotos.layoutManager = GridLayoutManager(this, 3)
        binding.rvPhotos.adapter = adapter

        binding.btnBack.setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }

        intent.getStringExtra(EXTRA_CAMERA_URI)?.let { uriStr ->
            viewModel.addImages(listOf(Uri.parse(uriStr)))
        }

        binding.layoutEmpty.setAction(R.string.empty_add_photos) { binding.btnAddPhotos.performClick() }
        binding.btnAddPhotos.setOnClickListener {
            pickImages.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }

        viewModel.images.observe(this) { uris ->
            adapter.submitList(uris)
            val count = uris.size
            binding.tvPhotoCount.text = if (count == 0) getString(R.string.photos) else getString(R.string.photo_count, count)
            binding.layoutEmpty.visibility = if (count == 0) View.VISIBLE else View.GONE
            binding.rvPhotos.visibility = if (count == 0) View.GONE else View.VISIBLE
        }

        viewModel.pdfState.observe(this) { state ->
            when (state) {
                is PhotosViewModel.PdfState.Idle -> {
                    binding.progressConverting.visibility = View.GONE
                    binding.btnConvertPrint.isEnabled = true
                    binding.btnConvertPrint.text = getString(R.string.btn_convert_print_pdf)
                }
                is PhotosViewModel.PdfState.Converting -> {
                    binding.progressConverting.visibility = View.VISIBLE
                    binding.btnConvertPrint.isEnabled = false
                    binding.btnConvertPrint.text = getString(R.string.converting)
                }
                is PhotosViewModel.PdfState.Ready -> {
                    binding.progressConverting.visibility = View.GONE
                    binding.btnConvertPrint.isEnabled = true
                    binding.btnConvertPrint.text = getString(R.string.btn_convert_print_pdf)
                    showRenamePdfDialog(state.file)
                    viewModel.resetPdfState()
                }
                is PhotosViewModel.PdfState.Failed -> {
                    binding.progressConverting.visibility = View.GONE
                    binding.btnConvertPrint.isEnabled = true
                    binding.btnConvertPrint.text = getString(R.string.btn_convert_print_pdf)
                    UiFeedback.show(this, state.error.toUserMessage(this), FeedbackKind.ERROR, long = true)
                    viewModel.resetPdfState()
                }
            }
        }

        binding.btnConvertPrint.setOnClickListener {
            if (viewModel.images.value.isNullOrEmpty()) {
                UiFeedback.show(this, R.string.toast_add_photos_first, FeedbackKind.WARNING)
            } else {
                viewModel.convertToPdf(this)
            }
        }
    }

    private fun showRenamePdfDialog(file: File) {
        val view = layoutInflater.inflate(R.layout.dialog_rename_file, null)
        val et = view.findViewById<android.widget.EditText>(R.id.et_file_name)
        val defaultName = "Photos_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())}"
        et.setText(defaultName)
        et.setSelection(defaultName.length)
        val dlg = AlertDialog.Builder(this).setView(view).setCancelable(false).create()
        view.findViewById<android.widget.Button>(R.id.btn_dismiss).setOnClickListener {
            file.delete()
            dlg.dismiss()
        }
        view.findViewById<android.widget.Button>(R.id.btn_rename).setOnClickListener {
            val name = et.text.toString().trim()
            val finalFile = if (name.isNotEmpty()) {
                val renamed = File(file.parent, "$name.pdf")
                file.renameTo(renamed)
                renamed
            } else {
                file
            }
            dlg.dismiss()
            startActivity(PdfPreviewActivity.createIntent(this, finalFile, finalFile.nameWithoutExtension))
        }
        dlg.show()
    }
}
