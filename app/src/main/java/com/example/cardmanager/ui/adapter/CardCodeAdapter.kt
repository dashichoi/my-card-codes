package com.example.cardmanager.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.cardmanager.data.CardCode
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.databinding.ItemCardCodeBinding
import com.example.cardmanager.ui.StatusStyles
import com.example.cardmanager.util.Formatters

class CardCodeAdapter(
    private val onClick: (CardCode) -> Unit,
    private val onLongClick: (CardCode, View) -> Unit
) : ListAdapter<CardCode, CardCodeAdapter.VH>(Diff) {

    class VH(val binding: ItemCardCodeBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemCardCodeBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = getItem(position)
        val b = holder.binding
        b.code.text = item.code
        b.meta.text = when (item.status) {
            CardStatus.GENERATED -> "${Formatters.friendlyTime(item.usedAt ?: item.importedAt)} 取出待发送"
            CardStatus.SHIPPED -> "${Formatters.friendlyTime(item.shippedAt ?: item.usedAt ?: item.importedAt)} 已发货"
            else -> "${Formatters.friendlyTime(item.importedAt)} 导入"
        }
        StatusStyles.cardStatus(b.status, item.status)
        b.root.setOnClickListener { onClick(item) }
        b.root.setOnLongClickListener {
            onLongClick(item, b.root)
            true
        }
    }

    private object Diff : DiffUtil.ItemCallback<CardCode>() {
        override fun areItemsTheSame(oldItem: CardCode, newItem: CardCode) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: CardCode, newItem: CardCode) = oldItem == newItem
    }
}
