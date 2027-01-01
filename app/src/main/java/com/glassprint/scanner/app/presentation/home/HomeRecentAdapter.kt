package com.glassprint.scanner.app.presentation.home

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HomeRecentAdapter(private val onOpen: (File) -> Unit) :
    ListAdapter<File, HomeRecentAdapter.VH>(DIFF) {

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val name: TextView = view.findViewById(R.id.recent_name)
        val date: TextView = view.findViewById(R.id.recent_date)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_home_recent, parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val file = getItem(position)
        holder.name.text = file.nameWithoutExtension
        holder.date.text = SimpleDateFormat("MMM dd", Locale.getDefault()).format(Date(file.lastModified()))
        holder.itemView.setOnClickListener { onOpen(file) }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<File>() {
            override fun areItemsTheSame(a: File, b: File) = a.absolutePath == b.absolutePath
            override fun areContentsTheSame(a: File, b: File) = a.lastModified() == b.lastModified()
        }
    }
}
