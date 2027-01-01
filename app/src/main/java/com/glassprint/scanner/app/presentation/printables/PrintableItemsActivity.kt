package com.glassprint.scanner.app.presentation.printables

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import com.glassprint.scanner.app.BuildConfig
import com.glassprint.scanner.app.databinding.ActivityPrintableItemsBinding
import com.glassprint.scanner.app.presentation.printables.adapters.PrintableAdapter
import com.glassprint.scanner.app.presentation.printables.models.PrintableItem

class PrintableItemsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPrintableItemsBinding

    companion object {
        const val EXTRA_CATEGORY_NAME = "extra_category_name"
        const val EXTRA_ITEMS_URLS = "extra_items_urls"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPrintableItemsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val categoryName = intent.getStringExtra(EXTRA_CATEGORY_NAME) ?: ""
        val itemUrls = intent.getStringArrayListExtra(EXTRA_ITEMS_URLS) ?: arrayListOf()

        binding.tvTitle.text = categoryName
        binding.btnBack.setOnClickListener { finish() }

        setupRecyclerView(categoryName, itemUrls)
    }

    private fun setupRecyclerView(categoryName: String, urls: List<String>) {
        val items = urls.mapIndexed { index, url ->
            PrintableItem(url, categoryName, index + 1)
        }

        val adapter = PrintableAdapter(items) { item ->
            startActivity(PrintablePreviewActivity.createIntent(this, item.url))
        }

        binding.rvItems.layoutManager = GridLayoutManager(this, 3)
        binding.rvItems.adapter = adapter
    }
}
