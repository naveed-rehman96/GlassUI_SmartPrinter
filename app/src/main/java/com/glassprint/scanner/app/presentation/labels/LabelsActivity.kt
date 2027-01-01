package com.glassprint.scanner.app.presentation.labels

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityLabelsBinding

class LabelsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLabelsBinding
    private lateinit var selectedTemplate: View
    private var shape = "rectangle"

    private val templateMap by lazy {
        listOf(
            binding.cardLabel2 to 2,
            binding.cardLabel4 to 4,
            binding.cardLabel6 to 6,
            binding.cardLabel8 to 8,
            binding.cardLabel15 to 15,
            binding.cardLabel18 to 18
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLabelsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        shape = intent.getStringExtra("shape") ?: "rectangle"

        binding.btnBack.setOnClickListener { finish() }

        templateMap.forEach { (cardView, _) ->
            cardView.setOnClickListener { selectTemplate(cardView) }
        }

        selectTemplate(binding.cardLabel4)

        binding.btnNext.setOnClickListener {
            val count = templateMap.firstOrNull { it.first === selectedTemplate }?.second ?: 4
            startActivity(Intent(this, LabelPreviewActivity::class.java).apply {
                putExtra("labelsPerSheet", count)
                putExtra("shape", shape)
            })
        }
    }

    private fun selectTemplate(card: View) {
        selectedTemplate = card
        templateMap.forEach { (cardView, _) ->
            val bg = if (cardView === card) R.drawable.glass_selected_background else R.drawable.glass_card_background
            cardView.setBackgroundResource(bg)
        }
    }
}
