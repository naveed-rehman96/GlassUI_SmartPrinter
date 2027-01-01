package com.glassprint.scanner.app.presentation.collage

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityCollageBinding
import com.glassprint.scanner.app.presentation.imagepreview.ImagePreviewActivity
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.UiFeedback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Picks several photos, auto-grids them onto a single canvas with customizable spacing,
 * corner radius, border, background, filter and an optional caption, then routes the
 * composed JPEG to [ImagePreviewActivity] (edit/save/share/print).
 */
class CollageActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCollageBinding
    private lateinit var adapter: CollagePhotoAdapter
    private val images = mutableListOf<Uri>()

    private var config = CollageConfig()
    private val canvasChips = mutableListOf<TextView>()

    private var swapMode = false
    private var swapFirstIndex = -1

    private val pickImages = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(6)
    ) { uris ->
        if (uris.isNotEmpty()) {
            images.addAll(uris)
            refreshList()
        }
    }

    private val previewLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.let { data ->
                config = CollageConfig.fromIntent(data)
                selectCanvasChip(config.ratioIndex)
                if (data.getBooleanExtra(ImagePreviewActivity.EXTRA_ENABLE_SWAP, false)) {
                    setSwapMode(true)
                    UiFeedback.show(this, R.string.collage_swap_hint, FeedbackKind.INFO)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCollageBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adapter = CollagePhotoAdapter(
            onRemove = { index -> images.removeAt(index); refreshList() },
            onSwapTap = { index -> onPhotoTapped(index) }
        )
        binding.rvPhotos.layoutManager = GridLayoutManager(this, 3)
        binding.rvPhotos.adapter = adapter

        setupCanvasRatioChips()

        binding.btnBack.setOnClickListener { finish() }
        binding.layoutEmpty.setAction(R.string.empty_add_photos) { binding.btnAddPhotos.performClick() }
        binding.btnAddPhotos.setOnClickListener {
            pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        binding.btnDesign.setOnClickListener { showDesignDialog() }
        binding.btnSwapToggle.setOnClickListener {
            setSwapMode(!swapMode)
        }

        binding.btnCreateCollage.setOnClickListener {
            if (images.size < 2) {
                UiFeedback.show(this, R.string.toast_select_two_photos, FeedbackKind.WARNING)
            } else {
                createCollage()
            }
        }

        refreshList()

    }

    private fun setSwapMode(enabled: Boolean) {
        swapMode = enabled
        swapFirstIndex = -1
        adapter.selectedForSwap = -1
        binding.btnSwapToggle.text = getString(if (swapMode) R.string.collage_swap_on else R.string.collage_swap_off)
        binding.btnSwapToggle.setBackgroundResource(if (swapMode) R.drawable.glass_chip_selected else R.drawable.glass_chip_unselected)
        binding.btnSwapToggle.setTextColor(ContextCompat.getColor(this, if (swapMode) R.color.white else R.color.colorTextPrimary))
    }

    private fun onPhotoTapped(index: Int) {
        if (!swapMode) return
        if (swapFirstIndex == -1) {
            swapFirstIndex = index
            adapter.selectedForSwap = index
        } else {
            if (swapFirstIndex != index) {
                val tmp = images[swapFirstIndex]
                images[swapFirstIndex] = images[index]
                images[index] = tmp
            }
            swapFirstIndex = -1
            adapter.selectedForSwap = -1
            refreshList()
        }
    }

    private fun setupCanvasRatioChips() {
        CollageEditorHelper.canvasRatios.forEachIndexed { index, option ->
            val chip = TextView(this).apply {
                text = getString(option.labelRes)
                textSize = 13f
                setPadding(28, 14, 28, 14)
                val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                lp.marginEnd = 10
                layoutParams = lp
                setOnClickListener {
                    config.ratioIndex = index
                    selectCanvasChip(index)
                }
            }
            canvasChips.add(chip)
            binding.llCanvasRatioChips.addView(chip)
        }
        selectCanvasChip(config.ratioIndex)
    }

    private fun selectCanvasChip(index: Int) {
        canvasChips.forEachIndexed { i, chip ->
            chip.setBackgroundResource(if (i == index) R.drawable.glass_chip_selected else R.drawable.glass_chip_unselected)
            chip.setTextColor(ContextCompat.getColor(this, if (i == index) R.color.white else R.color.colorTextPrimary))
        }
    }

    private fun showDesignDialog() {
        CollageEditorHelper.showEditDialog(
            activity = this,
            config = config,
            showManagePhotos = false,
            onApplied = { updated ->
                config = updated
                selectCanvasChip(config.ratioIndex)
            }
        )
    }

    private fun refreshList() {
        adapter.submitList(images)
        val count = images.size
        binding.tvPhotoCount.text = getString(R.string.collage_maker_title) + if (count > 0) " ($count)" else ""
        binding.layoutEmpty.visibility = if (count == 0) View.VISIBLE else View.GONE
        binding.rvPhotos.visibility = if (count == 0) View.GONE else View.VISIBLE
    }

    private fun createCollage() {
        binding.progressConverting.visibility = View.VISIBLE
        binding.btnCreateCollage.isEnabled = false
        val snapshot = images.toList()
        val currentConfig = config.copy()
        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching { CollageEditorHelper.buildCollageImage(this@CollageActivity, snapshot, currentConfig) }.getOrNull()
            }
            binding.progressConverting.visibility = View.GONE
            binding.btnCreateCollage.isEnabled = true
            if (file != null) {
                previewLauncher.launch(
                    ImagePreviewActivity.createCollageIntent(
                        context = this@CollageActivity,
                        imageFile = file,
                        title = getString(R.string.collage),
                        uris = snapshot,
                        config = currentConfig
                    )
                )
            } else {
                UiFeedback.show(this@CollageActivity, R.string.pdf_generation_failed, FeedbackKind.ERROR)
            }
        }
    }
}
