package com.glassprint.scanner.app.presentation.printables

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import kotlinx.coroutines.launch
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityPrintablesBinding
import com.glassprint.scanner.app.presentation.printables.adapters.CategoryAdapter
import com.glassprint.scanner.app.presentation.printables.models.PrintableCategory
import com.glassprint.scanner.app.presentation.printables.models.PrintableItem
import com.glassprint.scanner.app.util.Constants.BASE_URL
import com.google.gson.Gson
import com.google.gson.JsonObject
import java.io.InputStreamReader
import java.util.ArrayList

class PrintablesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPrintablesBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPrintablesBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }
        
        setupRecyclerView()
    }

    private fun setupRecyclerView() {
        binding.rvCategories.layoutManager = LinearLayoutManager(this)
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val categories = loadCategories()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                val adapter = CategoryAdapter(
                    categories = categories,
                    onSeeAllClick = { category ->
                        val intent = Intent(this@PrintablesActivity, PrintableItemsActivity::class.java).apply {
                            putExtra(PrintableItemsActivity.EXTRA_CATEGORY_NAME, category.name)
                            putStringArrayListExtra(PrintableItemsActivity.EXTRA_ITEMS_URLS, ArrayList(category.items.map { it.url }))
                        }
                        startActivity(intent)
                    },
                    onItemClick = { item ->
                        startActivity(PrintablePreviewActivity.createIntent(this@PrintablesActivity, item.url))
                    }
                )
                binding.rvCategories.adapter = adapter
            }
        }
    }

    private fun loadCategories(): List<PrintableCategory> {
        val categories = mutableListOf<PrintableCategory>()
        try {
            val inputStream = resources.openRawResource(R.raw.categories)
            val reader = InputStreamReader(inputStream)
            val jsonObject = Gson().fromJson(reader, JsonObject::class.java)
            val printablesArray = jsonObject.getAsJsonArray("Printables")

            printablesArray.forEach { element ->
                val obj = element.asJsonObject
                val name = obj.get("name").asString
                val count = obj.get("count").asInt
                
                val items = mutableListOf<PrintableItem>()
                val folderName = if (name == "Mothers Day") "Mothers+day" else name.replace(" ", "+")
                val fileNamePart = getFileNamePart(name)
                
                for (i in 1..count) {
                    val url = "${BASE_URL}${folderName}/Printabels_${fileNamePart}_${i}.png"
                    items.add(PrintableItem(url, name, i))
                }
                
                categories.add(PrintableCategory(name, count, items))
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return categories
    }

    private fun getFileNamePart(name: String): String {
        return when (name) {
            "Holiday Cards" -> "Holiday"
            "Math for Kids" -> "Math"
            "Mothers Day" -> "Mother"
            "Notes and Essay" -> "Notes"
            "Quotations" -> "Quotation"
            else -> name.replace(" ", "_")
        }
    }
}
