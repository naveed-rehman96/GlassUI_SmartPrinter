package com.glassprint.scanner.app.presentation.clipboard

import android.graphics.BitmapFactory
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ItemClipboardClipBinding
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ClipboardAdapter(
    private val isPrivateUnlocked: () -> Boolean,
    private val onTogglePin: (ClipItem) -> Unit,
    private val onToggleFavorite: (ClipItem) -> Unit,
    private val onCopy: (ClipItem) -> Unit,
    private val onEdit: (ClipItem) -> Unit,
    private val onPrint: (ClipItem) -> Unit,
    private val onMore: (ClipItem, View) -> Unit,
    private val onCardClick: (ClipItem) -> Unit
) : RecyclerView.Adapter<ClipboardAdapter.ClipViewHolder>() {

    private val items = mutableListOf<ClipItem>()
    private val dateFormat = SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.US)

    fun submitList(newItems: List<ClipItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ClipViewHolder {
        val binding = ItemClipboardClipBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ClipViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ClipViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class ClipViewHolder(
        private val binding: ItemClipboardClipBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: ClipItem) {
            val lockedAndHidden = item.isLocked && !isPrivateUnlocked()

            // Card border style: warm orange border when pinned, subtle gray border otherwise
            binding.cardRoot.setBackgroundResource(
                if (item.isPinned) R.drawable.glass_card_pinned
                else R.drawable.glass_card_background
            )

            // Category badge & formatted date/time
            binding.tvCategoryBadge.text = item.category
            binding.tvTimestamp.text = dateFormat.format(Date(item.timestamp))

            // Lock badge visibility
            binding.ivLockBadge.visibility = if (item.isLocked) View.VISIBLE else View.GONE

            // Pin & Favorite icons
            binding.btnPin.setImageResource(
                if (item.isPinned) R.drawable.ic_clip_pin_filled
                else R.drawable.ic_clip_pin_outline
            )
            binding.btnFavorite.setImageResource(
                if (item.isFavorite) R.drawable.ic_clip_star_filled
                else R.drawable.ic_clip_star_outline
            )

            // Content: masked if locked, image if image clip, or text
            if (lockedAndHidden) {
                binding.tvClipText.visibility = View.VISIBLE
                binding.tvClipText.text = "•••••••••••• •••••••• ••••••••••\n🔒 Private clip — tap to unlock"
                binding.ivClipImage.visibility = View.GONE
            } else if (!item.imagePath.isNullOrBlank() && File(item.imagePath).exists()) {
                val bmp = BitmapFactory.decodeFile(item.imagePath)
                if (bmp != null) {
                    binding.ivClipImage.visibility = View.VISIBLE
                    binding.ivClipImage.setImageBitmap(bmp)
                } else {
                    binding.ivClipImage.visibility = View.GONE
                }
                if (item.text.isNotBlank()) {
                    binding.tvClipText.visibility = View.VISIBLE
                    binding.tvClipText.text = item.text
                } else {
                    binding.tvClipText.visibility = View.GONE
                }
            } else {
                binding.ivClipImage.visibility = View.GONE
                binding.tvClipText.visibility = View.VISIBLE
                binding.tvClipText.text = item.text
            }

            // Listeners
            binding.btnPin.setOnClickListener { onTogglePin(item) }
            binding.btnFavorite.setOnClickListener { onToggleFavorite(item) }
            binding.btnCopy.setOnClickListener { onCopy(item) }
            binding.btnEdit.setOnClickListener { onEdit(item) }
            binding.btnPrint.setOnClickListener { onPrint(item) }
            binding.btnMore.setOnClickListener { view -> onMore(item, view) }
            binding.cardRoot.setOnClickListener { onCardClick(item) }
        }
    }
}
