package com.glassprint.scanner.app.presentation.contacts

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ItemContactBinding

class ContactsAdapter(
    private val onSelectionChanged: (selectedCount: Int, totalCount: Int) -> Unit
) : RecyclerView.Adapter<ContactsAdapter.ViewHolder>() {

    private val items = mutableListOf<Contact>()
    private val selectedIds = mutableSetOf<String>()

    inner class ViewHolder(val binding: ItemContactBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemContactBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val contact = items[position]
        val isSelected = contact.id in selectedIds

        holder.binding.tvName.text = contact.name
        holder.binding.tvPhone.text = contact.phone
        holder.binding.tvInitial.text = contact.name.firstOrNull()?.uppercase() ?: holder.binding.root.context.getString(R.string.contact_initial_fallback)
        holder.binding.checkbox.isChecked = isSelected

        holder.binding.root.setOnClickListener {
            if (contact.id in selectedIds) selectedIds.remove(contact.id)
            else selectedIds.add(contact.id)
            notifyItemChanged(position)
            onSelectionChanged(selectedIds.size, items.size)
        }
    }

    override fun getItemCount() = items.size

    fun submitList(list: List<Contact>) {
        // Preserve selection state across list updates (e.g. search)
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
        onSelectionChanged(selectedIds.size, items.size)
    }

    fun selectAll(select: Boolean) {
        if (select) selectedIds.addAll(items.map { it.id })
        else selectedIds.removeAll(items.map { it.id }.toSet())
        notifyDataSetChanged()
        onSelectionChanged(selectedIds.size, items.size)
    }

    fun getSelectedContacts(): List<Contact> = items.filter { it.id in selectedIds }

    fun getSelectedCount() = selectedIds.size
}
