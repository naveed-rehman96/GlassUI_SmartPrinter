package com.glassprint.scanner.app.presentation.labels

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import kotlinx.coroutines.launch
import com.glassprint.scanner.app.BuildConfig
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityLabelShapesBinding
import com.glassprint.scanner.app.presentation.printables.PrintableItemsActivity
import com.glassprint.scanner.app.presentation.printables.PrintablePreviewActivity
import com.glassprint.scanner.app.presentation.printables.adapters.CategoryAdapter
import com.glassprint.scanner.app.presentation.printables.models.PrintableCategory
import com.glassprint.scanner.app.presentation.printables.models.PrintableItem
import com.glassprint.scanner.app.util.Constants.LABELS_BASE_URL
import com.google.gson.Gson
import com.google.gson.JsonObject
import java.io.InputStreamReader
import java.util.ArrayList

class LabelShapesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLabelShapesBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLabelShapesBinding.inflate(layoutInflater)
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
                        val intent = Intent(this@LabelShapesActivity, PrintableItemsActivity::class.java).apply {
                            putExtra(PrintableItemsActivity.EXTRA_CATEGORY_NAME, category.name)
                            putStringArrayListExtra(PrintableItemsActivity.EXTRA_ITEMS_URLS, ArrayList(category.items.map { it.url }))
                        }
                        startActivity(intent)

                    },
                    onItemClick = { item ->
                        startActivity(PrintablePreviewActivity.createIntent(this@LabelShapesActivity, item.url))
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
            val labelsArray = jsonObject.getAsJsonArray("Labels")

            labelsArray.forEach { element ->
                val obj = element.asJsonObject
                val name = obj.get("name").asString
                val count = obj.get("count").asInt
                
                val items = mutableListOf<PrintableItem>()
                val folderName = name.replace(" ", "+")
                val fileNamePart = when (name) {
                    "Valentines Day" -> "Valentine"
                    "New Year" -> "Newyear"
                    else -> name.replace(" ", "_")
                }
                
                for (i in 1..count) {
                    val url = "${LABELS_BASE_URL}${folderName}/Labels_${fileNamePart}_${i}.png"
                    items.add(PrintableItem(url, name, i))
                }
                
                categories.add(PrintableCategory(name, count, items))
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return categories
    }
}
