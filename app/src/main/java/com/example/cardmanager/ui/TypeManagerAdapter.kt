package com.example.cardmanager.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.cardmanager.data.CardTypeEntity
import com.example.cardmanager.databinding.ItemTypeManagerBinding

/** 类型管理对话框里的列表适配器。 */
class TypeManagerAdapter(
    private val onRename: (CardTypeEntity) -> Unit,
    private val onDelete: (CardTypeEntity) -> Unit
) : ListAdapter<CardTypeEntity, TypeManagerAdapter.VH>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemTypeManagerBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = getItem(position)
        holder.binding.typeName.text = item.name + if (item.isArchived) " · 已停用" else ""
        holder.binding.btnDelete.text = "管理"
        holder.binding.btnDelete.contentDescription = "管理 ${item.name}，停用、恢复或删除空类型"
        holder.binding.btnRename.setOnClickListener { onRename(item) }
        holder.binding.btnDelete.setOnClickListener { onDelete(item) }
    }

    class VH(val binding: ItemTypeManagerBinding) : RecyclerView.ViewHolder(binding.root)

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<CardTypeEntity>() {
            override fun areItemsTheSame(a: CardTypeEntity, b: CardTypeEntity) = a.key == b.key
            override fun areContentsTheSame(a: CardTypeEntity, b: CardTypeEntity) = a == b
        }
    }
}
