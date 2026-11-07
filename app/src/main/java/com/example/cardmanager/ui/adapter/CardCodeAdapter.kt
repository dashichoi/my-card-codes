package com.example.cardmanager.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.example.cardmanager.R
import com.example.cardmanager.util.CardExpiry
import com.example.cardmanager.util.ExpiryText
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

    private var now = System.currentTimeMillis()

    fun refreshExpiry(now: Long) {
        val previous = this.now
        this.now = now
        currentList.forEachIndexed { index, item ->
            if (item.expiresAt != null && CardExpiry.label(item.expiresAt, previous) != CardExpiry.label(item.expiresAt, now)) {
                notifyItemChanged(index, EXPIRY_PAYLOAD)
            }
        }
    }

    override fun onBindViewHolder(holder: VH, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.all { it == EXPIRY_PAYLOAD }) {
            bindExpiry(holder.binding, getItem(position))
        } else super.onBindViewHolder(holder, position, payloads)
    }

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
            CardStatus.GENERATED -> "${Formatters.friendlyTime(item.usedAt ?: item.importedAt)} 取出 · 待确认发货"
            CardStatus.SHIPPED -> "${Formatters.friendlyTime(item.shippedAt ?: item.usedAt ?: item.importedAt)} 已发货"
            else -> "${Formatters.friendlyTime(item.importedAt)} 导入"
        }
        bindExpiry(b, item)
        b.root.setOnClickListener { onClick(item) }
        b.btnCardMore.setOnClickListener { onLongClick(item, it) }
        b.root.setOnLongClickListener {
            onLongClick(item, b.root)
            true
        }
    }

    private fun bindExpiry(b: ItemCardCodeBinding, item: CardCode) {
        val expired = CardExpiry.isExpired(item.expiresAt, now)
        val warning = expired || CardExpiry.isSoon(item.expiresAt, now)
        val color = ContextCompat.getColor(b.root.context, if (warning) R.color.amber_text else R.color.text_secondary)
        StatusStyles.cardStatus(b.status, b.statusDot, item.status)
        if (item.status == CardStatus.GENERATED) b.status.text = "待确认"
        if (expired && item.status == CardStatus.UNUSED) {
            b.status.text = "已过期"
            b.status.setTextColor(color)
            b.statusDot.backgroundTintList = ContextCompat.getColorStateList(b.root.context, R.color.amber_text)
        }
        b.expiry.isVisible = true
        b.expiry.setTextColor(color)
        b.expiry.text = item.expiresAt?.let { "到期 ${ExpiryText.format(it)} · ${CardExpiry.label(it, now)}" } ?: "不设期限"
    }

    private companion object { const val EXPIRY_PAYLOAD = "expiry" }

    private object Diff : DiffUtil.ItemCallback<CardCode>() {
        override fun areItemsTheSame(oldItem: CardCode, newItem: CardCode) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: CardCode, newItem: CardCode) = oldItem == newItem
    }
}
