package com.glassprint.scanner.app.presentation.home

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.LayoutRes
import androidx.annotation.StringRes
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.R

data class HomeTile(
    @DrawableRes val icon: Int,
    @StringRes val label: Int,
    val onClick: () -> Unit
)

/** One adapter for every feature list on Home; [layout] decides how a tile looks. */
class HomeTileAdapter(private val tiles: List<HomeTile>, @LayoutRes private val layout: Int) :
    RecyclerView.Adapter<HomeTileAdapter.VH>() {

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.tile_icon)
        val label: TextView = view.findViewById(R.id.tile_label)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(layout, parent, false))

    override fun getItemCount() = tiles.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val tile = tiles[position]
        val name = holder.itemView.context.getString(tile.label)
        holder.icon.setImageResource(tile.icon)
        holder.label.text = name
        holder.itemView.contentDescription = name
        holder.itemView.setOnClickListener { tile.onClick() }
    }
}
