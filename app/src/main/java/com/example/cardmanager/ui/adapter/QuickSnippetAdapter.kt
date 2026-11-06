package com.example.cardmanager.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.cardmanager.R
import com.example.cardmanager.data.QuickSnippet
import com.example.cardmanager.databinding.ItemQuickSnippetBinding
import com.example.cardmanager.util.Formatters

class QuickSnippetAdapter(
    private val onOpen: (QuickSnippet) -> Unit,
    private val onEdit: (QuickSnippet) -> Unit,
    private val onPin: (QuickSnippet) -> Unit,
    private val onCopy: (QuickSnippet) -> Unit = onOpen
) : ListAdapter<QuickSnippet, QuickSnippetAdapter.VH>(Diff) {

    class VH(val binding: ItemQuickSnippetBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemQuickSnippetBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = getItem(position)
        val b = holder.binding
        val displayTitle = item.displayTitle()
        val flattened = item.content.trim().replace(Regex("\\s+"), " ")
        // 没填标题时，列表标题就是正文首行，正文预览里就不再重复这一行
        val preview = if (item.title.isBlank() && flattened.startsWith(displayTitle)) {
            flattened.removePrefix(displayTitle)
                .trimStart(' ', '，', '。', '：', ':', '-', '—')
        } else {
            flattened
        }.take(120)
        b.title.text = displayTitle
        b.content.text = preview
        b.content.isVisible = preview.isNotEmpty()
        b.meta.text = b.root.context.getString(
            R.string.quick_updated,
            Formatters.friendlyTime(item.updatedAt)
        ) + " · " + b.root.context.getString(R.string.quick_item_hint)
        if (item.imageNames().isNotEmpty()) b.meta.text = "${item.imageNames().size} 张图片 · ${b.meta.text}"
        if (item.isPinned) b.meta.text = b.root.context.getString(R.string.quick_pinned) + " · " + b.meta.text
        b.btnPin.contentDescription = b.root.context.getString(if (item.isPinned) R.string.quick_unpin else R.string.quick_pin)
        b.btnPin.imageTintList = ContextCompat.getColorStateList(b.root.context,
            if (item.isPinned) R.color.brand else R.color.text_tertiary)
        b.btnPin.setOnClickListener { onPin(item) }
        b.root.setOnClickListener { onOpen(item) }
        b.btnEdit.setOnClickListener { onEdit(item) }
        b.btnCopyText.text = if (item.content.isBlank() && item.imageNames().isNotEmpty()) "复制首张图片" else "复制文字"
        b.btnCopyText.setOnClickListener { onCopy(item) }
        b.btnDetails.text = if (item.imageNames().isNotEmpty()) "图片与详情" else "查看全文"
        b.btnDetails.setOnClickListener { onOpen(item) }
    }

    private object Diff : DiffUtil.ItemCallback<QuickSnippet>() {
        override fun areItemsTheSame(oldItem: QuickSnippet, newItem: QuickSnippet) =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: QuickSnippet, newItem: QuickSnippet) =
            oldItem == newItem
    }
}
