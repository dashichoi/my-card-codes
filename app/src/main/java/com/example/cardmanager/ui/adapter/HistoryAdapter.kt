package com.example.cardmanager.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.cardmanager.data.DeliveryRecord
import com.example.cardmanager.databinding.ItemHistoryHeaderBinding
import com.example.cardmanager.databinding.ItemHistoryRecordBinding
import com.example.cardmanager.ui.StatusStyles
import com.example.cardmanager.util.Formatters

sealed interface HistoryRow {
    data class Header(val title: String) : HistoryRow
    data class Record(val record: DeliveryRecord, val typeName: String = record.type) : HistoryRow
}

class HistoryAdapter(
    private val onClick: (DeliveryRecord) -> Unit
) : ListAdapter<HistoryRow, RecyclerView.ViewHolder>(Diff) {

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is HistoryRow.Header -> TYPE_HEADER
        is HistoryRow.Record -> TYPE_RECORD
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            HeaderVH(ItemHistoryHeaderBinding.inflate(inflater, parent, false))
        } else {
            RecordVH(ItemHistoryRecordBinding.inflate(inflater, parent, false), onClick)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is HistoryRow.Header -> (holder as HeaderVH).binding.header.text = row.title
            is HistoryRow.Record -> (holder as RecordVH).bind(row.record, row.typeName)
        }
    }

    class HeaderVH(val binding: ItemHistoryHeaderBinding) : RecyclerView.ViewHolder(binding.root)

    class RecordVH(
        val binding: ItemHistoryRecordBinding,
        private val onClick: (DeliveryRecord) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(record: DeliveryRecord, typeName: String) {
            val b = binding
            b.typeName.text = typeName
            StatusStyles.typeBadge(b.badge, record.type)
            b.code.text = record.code
            b.whenText.text = Formatters.clock(record.createdAt)
            b.status.let { StatusStyles.recordStatus(it, record.status) }
            b.snippet.text = snippetOf(record)
            b.root.setOnClickListener { onClick(record) }
        }

        private fun snippetOf(record: DeliveryRecord): String {
            val line = record.content.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() && !it.contains(record.code) }
                ?: record.content.trim()
            return line.replace("\n", " ").take(70)
        }
    }

    private object Diff : DiffUtil.ItemCallback<HistoryRow>() {
        override fun areItemsTheSame(oldItem: HistoryRow, newItem: HistoryRow): Boolean = when {
            oldItem is HistoryRow.Header && newItem is HistoryRow.Header -> oldItem.title == newItem.title
            oldItem is HistoryRow.Record && newItem is HistoryRow.Record -> oldItem.record.id == newItem.record.id
            else -> false
        }

        override fun areContentsTheSame(oldItem: HistoryRow, newItem: HistoryRow): Boolean =
            oldItem == newItem
    }

    private companion object {
        const val TYPE_HEADER = 0
        const val TYPE_RECORD = 1
    }
}
