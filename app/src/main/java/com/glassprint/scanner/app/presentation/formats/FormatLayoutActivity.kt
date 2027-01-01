package com.glassprint.scanner.app.presentation.formats

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import com.glassprint.scanner.app.BuildConfig
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityFormatLayoutBinding
import com.glassprint.scanner.app.presentation.labels.LabelPreviewActivity

class FormatLayoutActivity : AppCompatActivity() {

    private data class FormatOption(val cardView: View, val count: Int)

    private lateinit var binding: ActivityFormatLayoutBinding

    private val options by lazy {
        listOf(
            FormatOption(binding.cardFormat2, 2),
            FormatOption(binding.cardFormat4, 4),
            FormatOption(binding.cardFormat6, 6),
            FormatOption(binding.cardFormat8, 8)
        )
    }

    private var selectedCount = 2

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFormatLayoutBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }

        options.forEach { opt ->
            opt.cardView.setOnClickListener {
                selectedCount = opt.count
                updateCardStates()
            }
        }

        updateCardStates()

        binding.btnNext.setOnClickListener {
            openPreviewLabel()
        }
    }

    private fun openPreviewLabel() {
        startActivity(
            Intent(this, LabelPreviewActivity::class.java).apply {
                putExtra("labelsPerSheet", selectedCount)
                putExtra("shape", "rectangle")
            }
        )
    }

    private fun updateCardStates() {
        val selectedColor = getColor(R.color.colorPrimary)
        val unselectedColor = getColor(R.color.colorBorder)

        options.forEach { opt ->
            val isSelected = opt.count == selectedCount
            opt.cardView.setBackgroundResource(
                if (isSelected) R.drawable.glass_selected_background
                else R.drawable.glass_card_background
            )
            tintSlots(opt.cardView, if (isSelected) selectedColor else unselectedColor)
        }
    }

    /** Recursively finds all Views tagged "slot" inside [root] and sets their background color. */
    private fun tintSlots(root: View, color: Int) {
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) tintSlots(root.getChildAt(i), color)
        } else if (root.tag == "slot") {
            root.setBackgroundColor(color)
        }
    }
}
