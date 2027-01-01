package com.glassprint.scanner.app.presentation.print

import androidx.recyclerview.widget.GridLayoutManager
import com.glassprint.scanner.app.util.ui.ScreenUtil
import android.os.Bundle
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityPrintHistoryBinding
import com.glassprint.scanner.app.databinding.ItemPrintHistoryBinding
import com.glassprint.scanner.app.presentation.printer.PrintCoordinator
import com.glassprint.scanner.app.util.ui.AppDialog
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.UiFeedback
import java.io.File

/** Last print jobs with a one-tap "Print again". */
class PrintHistoryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPrintHistoryBinding
    private lateinit var adapter: HistoryAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ScreenUtil.applyOrientationPolicy(this)
        binding = ActivityPrintHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adapter = HistoryAdapter { record -> printAgain(record) }
        binding.rvHistory.layoutManager = GridLayoutManager(this, ScreenUtil.spanCount(this))
        binding.rvHistory.adapter = adapter
        binding.btnBack.setOnClickListener { finish() }
        binding.btnClear.setOnClickListener {
            AppDialog.with(this)
                .kind(FeedbackKind.WARNING)
                .icon(R.drawable.ic_fb_delete)
                .title(R.string.print_history_clear)
                .message(R.string.print_history_clear_confirm)
                .primary(R.string.print_history_clear, destructive = true) {
                    PrintHistoryStore.clear(this)
                    refresh()
                    UiFeedback.show(this, R.string.print_history_cleared, FeedbackKind.SUCCESS)
                }
                .secondary(R.string.btn_cancel)
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val records = PrintHistoryStore.all(this)
        adapter.submit(records)
        binding.empty.visibility = if (records.isEmpty()) View.VISIBLE else View.GONE
        binding.rvHistory.visibility = if (records.isEmpty()) View.GONE else View.VISIBLE
        binding.btnClear.visibility = if (records.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun printAgain(record: PrintRecord) {
        val file = File(record.filePath)
        if (!file.exists()) {
            UiFeedback.show(this, R.string.print_history_file_missing, FeedbackKind.WARNING)
            return
        }
        PrintCoordinator.print(this, file, record.documentName)
    }

    private class HistoryAdapter(private val onAgain: (PrintRecord) -> Unit) :
        RecyclerView.Adapter<HistoryAdapter.Holder>() {

        private var items: List<PrintRecord> = emptyList()

        fun submit(list: List<PrintRecord>) {
            items = list
            notifyDataSetChanged()
        }

        class Holder(val b: ItemPrintHistoryBinding) : RecyclerView.ViewHolder(b.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(ItemPrintHistoryBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val r = items[position]
            val ctx = holder.itemView.context
            val b = holder.b
            b.tvName.text = r.documentName
            val pages = ctx.resources.getQuantityString(R.plurals.plural_pages, r.pages, r.pages)
            val status = ctx.getString(if (r.success) R.string.print_history_sent else R.string.print_history_failed)
            b.tvMeta.text = ctx.getString(R.string.print_history_meta, r.printerName, "$pages · $status")
            val ageMs = System.currentTimeMillis() - r.timestamp
            b.tvTime.text = if (ageMs < DateUtils.MINUTE_IN_MILLIS) ctx.getString(R.string.print_history_just_now)
            else DateUtils.getRelativeTimeSpanString(r.timestamp, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
            b.flStatus.setBackgroundResource(if (r.success) R.drawable.bg_kind_circle_success else R.drawable.bg_kind_circle_error)
            b.ivStatus.setImageResource(if (r.success) R.drawable.ic_fb_success else R.drawable.ic_fb_error)
            b.ivStatus.setColorFilter(ContextCompat.getColor(ctx, if (r.success) R.color.colorSuccess else R.color.colorError))
            b.btnAgain.setOnClickListener { onAgain(r) }
        }
    }
}
