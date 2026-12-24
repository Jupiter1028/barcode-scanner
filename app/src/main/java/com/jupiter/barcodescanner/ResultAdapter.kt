package com.jupiter.barcodescanner

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class ResultAdapter(private val onDelete: (Int) -> Unit) : RecyclerView.Adapter<ResultAdapter.VH>() {

    private val items = mutableListOf<String>()

    fun submit(newItems: List<String>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val valueText: TextView = view.findViewById(R.id.valueText)
        val deleteButton: ImageButton = view.findViewById(R.id.deleteButton)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_result, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.valueText.text = items[position]
        holder.deleteButton.setOnClickListener { onDelete(holder.bindingAdapterPosition) }
    }

    override fun getItemCount() = items.size
}
