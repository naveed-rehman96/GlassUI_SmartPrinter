package com.glassprint.scanner.app.presentation.language

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.util.LocaleHelper

class LanguageAdapter(
    private val onSelected: (LocaleHelper.Language) -> Unit
) : RecyclerView.Adapter<LanguageAdapter.VH>() {

    private val items = LocaleHelper.languages
    private var selectedCode: String = "en"

    fun setSelected(code: String) {
        val old = items.indexOfFirst { it.code == selectedCode }
        selectedCode = code
        val new = items.indexOfFirst { it.code == selectedCode }
        if (old >= 0) notifyItemChanged(old)
        if (new >= 0) notifyItemChanged(new)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = VH(
        LayoutInflater.from(parent.context).inflate(R.layout.item_language, parent, false)
    )

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val lang = items[position]
        val selected = lang.code == selectedCode
        holder.tvFlag.text = lang.flag
        holder.tvNative.text = lang.nativeName
        holder.tvEnglish.text = lang.englishName
        holder.ivCheck.visibility = if (selected) View.VISIBLE else View.INVISIBLE
        holder.itemView.isSelected = selected
        holder.itemView.setOnClickListener {
            setSelected(lang.code)
            onSelected(lang)
        }
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val tvFlag: TextView = view.findViewById(R.id.tv_flag)
        val tvNative: TextView = view.findViewById(R.id.tv_native_name)
        val tvEnglish: TextView = view.findViewById(R.id.tv_english_name)
        val ivCheck: ImageView = view.findViewById(R.id.iv_check)
    }
}
