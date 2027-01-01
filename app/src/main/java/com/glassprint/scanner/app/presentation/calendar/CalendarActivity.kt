package com.glassprint.scanner.app.presentation.calendar

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityCalendarBinding
import java.text.DateFormatSymbols
import java.util.Calendar

class CalendarActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCalendarBinding

    private val designs = CalendarDesign.entries
    private val year = 2026

    private var selectedMonth: Int = Calendar.getInstance().get(Calendar.MONTH) + 1
    private var selectedDesign: CalendarDesign = designs.first()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCalendarBinding.inflate(layoutInflater)
        setContentView(binding.root)

        supportActionBar?.apply {
            title = getString(R.string.calendar)
            setDisplayHomeAsUpEnabled(true)
        }

        binding.btnBack.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        setupMonthRecyclerView()
        setupLayoutRecyclerView()

        binding.btnNext.setOnClickListener {
            moveUser()
        }

    }

    private fun moveUser() {
        val intent = Intent(this, CalendarCustomizeActivity::class.java).apply {
            putExtra(CalendarCustomizeActivity.EXTRA_DESIGN, selectedDesign.name)
            putExtra(CalendarCustomizeActivity.EXTRA_MONTH, selectedMonth)
            putExtra(CalendarCustomizeActivity.EXTRA_YEAR, year)
        }
        startActivity(intent)
    }

    private fun setupMonthRecyclerView() {
        val startIndex = selectedMonth - 1
        val monthNames = DateFormatSymbols.getInstance().shortMonths.take(12)
        val monthAdapter = MonthAdapter(monthNames, startIndex) { index ->
            selectedMonth = index + 1
        }
        binding.rvMonths.apply {
            layoutManager = LinearLayoutManager(this@CalendarActivity, LinearLayoutManager.HORIZONTAL, false)
            adapter = monthAdapter
            scrollToPosition(startIndex)
        }
    }

    private fun setupLayoutRecyclerView() {
        val layoutAdapter = CalendarLayoutAdapter(designs, selectedMonth, year, 0) { design ->
            selectedDesign = design
        }
        binding.rvLayouts.apply {
            layoutManager = GridLayoutManager(this@CalendarActivity, 2)
            adapter = layoutAdapter
        }
    }
}
