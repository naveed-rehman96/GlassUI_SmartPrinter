package com.glassprint.scanner.app.presentation.home

import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.PermissionHelper
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.BottomSheetAddImageBinding
import com.glassprint.scanner.app.presentation.photos.PhotosActivity
import java.io.File

class AddImageBottomSheet : BottomSheetDialogFragment() {

    companion object {
        const val TAG = "AddImageBottomSheet"
    }

    private var _binding: BottomSheetAddImageBinding? = null
    private val binding get() = _binding!!
    private var pendingCameraUri: Uri? = null

    private val takePicture = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) {
            pendingCameraUri?.let { uri ->
                startActivity(
                    Intent(requireContext(), PhotosActivity::class.java)
                        .putExtra(PhotosActivity.EXTRA_CAMERA_URI, uri.toString())
                )
                dismiss()
            }
        }
    }

    private val requestCameraPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchCamera()
        else if (PermissionHelper.isPermanentlyDenied(requireActivity(), Manifest.permission.CAMERA)) {
            PermissionHelper.showOpenSettings(requireActivity(), R.string.perm_camera_denied)
        } else {
            UiFeedback.show(requireContext(), R.string.toast_camera_permission, FeedbackKind.WARNING)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetAddImageBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnCloseSheet.setOnClickListener { dismiss() }

        binding.btnOpenGallery.setOnClickListener {
            dismiss()
            startActivity(Intent(requireContext(), PhotosActivity::class.java))
        }

        binding.btnOpenCamera.setOnClickListener {
            PermissionHelper.requestWithRationale(
                requireActivity(), Manifest.permission.CAMERA, requestCameraPermission,
                R.string.perm_camera_title, R.string.perm_camera_msg, R.drawable.ic_camera
            ) { launchCamera() }
        }
    }

    private fun launchCamera() {
        val imageFile = File(requireContext().cacheDir, "camera_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            requireContext(),
            "${requireContext().packageName}.provider",
            imageFile
        )
        pendingCameraUri = uri
        takePicture.launch(uri)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
