package com.glassprint.scanner.app.util.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.BottomSheetOptionsBinding
import com.glassprint.scanner.app.databinding.ItemOptionRowBinding
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/** Option in an [OptionPickerBottomSheet]. */
data class PickerOption(
    val id: String,
    val title: String,
    val description: String? = null,
    @DrawableRes val icon: Int = 0
)

/** Generic single-choice bottom sheet: title, subtitle and a list of cards with a check on the selected one. */
class OptionPickerBottomSheet : BottomSheetDialogFragment() {

    var title: String = ""
    var subtitle: String? = null
    var options: List<PickerOption> = emptyList()
    var selectedId: String? = null
    var onSelected: ((PickerOption) -> Unit)? = null

    private var _binding: BottomSheetOptionsBinding? = null
    private val binding get() = _binding!!

    override fun getTheme(): Int = R.style.AppBottomSheetDialogTheme

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetOptionsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // The callback does not survive process death / recreation, so there is nothing useful to show.
        if (onSelected == null) {
            dismissAllowingStateLoss()
            return
        }
        binding.tvTitle.text = title
        binding.tvSubtitle.text = subtitle
        binding.tvSubtitle.visibility = if (subtitle.isNullOrEmpty()) View.GONE else View.VISIBLE

        options.forEach { option ->
            val row = ItemOptionRowBinding.inflate(layoutInflater, binding.llOptions, false)
            row.tvTitle.text = option.title
            row.tvDesc.text = option.description
            row.tvDesc.visibility = if (option.description.isNullOrEmpty()) View.GONE else View.VISIBLE
            if (option.icon != 0) row.ivIcon.setImageResource(option.icon)
            val selected = option.id == selectedId
            row.ivCheck.visibility = if (selected) View.VISIBLE else View.INVISIBLE
            row.root.setBackgroundResource(if (selected) R.drawable.glass_selected_background else R.drawable.glass_option_row)
            row.root.setOnClickListener {
                onSelected?.invoke(option)
                dismissAllowingStateLoss()
            }
            binding.llOptions.addView(row.root)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "OptionPickerBottomSheet"
    }
}
