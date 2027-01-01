package com.glassprint.scanner.app.presentation.language

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.glassprint.scanner.app.databinding.BottomSheetLanguageBinding
import com.glassprint.scanner.app.presentation.main.MainActivity
import com.glassprint.scanner.app.presentation.splash.SplashActivity
import com.glassprint.scanner.app.util.LocaleHelper

class LanguageBottomSheet : BottomSheetDialogFragment() {

    companion object {
        const val TAG = "LanguageBottomSheet"
    }

    private var _binding: BottomSheetLanguageBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetLanguageBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val savedCode = LocaleHelper.getSavedCode(requireContext())
        val adapter = LanguageAdapter { lang ->
            if (lang.code == savedCode) {
                dismiss()
                return@LanguageAdapter
            }
            LocaleHelper.apply(requireActivity(), lang.code)
            val activity = requireActivity()
            val intent = Intent(activity, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            }
            activity.startActivity(intent)
            activity.overridePendingTransition(
                android.R.anim.fade_in,
                android.R.anim.fade_out
            )
            activity.finish()
        }
        adapter.setSelected(savedCode)

        binding.rvLanguages.layoutManager = LinearLayoutManager(requireContext())
        binding.rvLanguages.adapter = adapter
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
