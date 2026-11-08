package com.example.cardmanager.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckedTextView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.R
import com.example.cardmanager.data.CardCode
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.databinding.DialogInventoryBulkBinding
import com.example.cardmanager.util.CardExpiry
import com.example.cardmanager.util.ExpiryText
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class InventoryBulkDialog : InventoryFullscreenDialog() {
    /** 底部半屏列表弹层，与导入卡密 / 选择类型一致。 */
    override val halfSheetRatio: Float = 0.72f
    override val halfSheetFillHeight: Boolean = true
    private var _binding: DialogInventoryBulkBinding? = null
    private val ui get() = _binding!!
    private var cards = emptyList<CardCode>()
    private val selected = linkedSetOf<Long>()
    private val repository get() = (requireActivity().application as CardManagerApp).repository
    private val type get() = requireArguments().getString("type")!!
    private val typeName get() = requireArguments().getString("name").orEmpty()
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        DialogInventoryBulkBinding.inflate(inflater, container, false).also { _binding = it }.root

    override fun onViewCreated(view: View, state: Bundle?) {
        applyBottomInsets(view)
        selected.addAll(state?.getLongArray("selection")?.toList().orEmpty())
        ui.bulkTitle.text = "批量管理 · $typeName"
        ui.bulkClose.setOnClickListener { requestClose() }
        ui.bulkSelectAll.setOnClickListener {
            if (!busy) {
                if (cards.isNotEmpty() && selected.size == cards.size) selected.clear()
                else selected.addAll(cards.map { it.id })
                syncSelection()
            }
        }
        ui.bulkList.setOnItemClickListener { _, _, position, _ ->
            if (busy) return@setOnItemClickListener
            val id = cards[position].id
            if (!selected.add(id)) selected.remove(id)
            syncSelection()
        }
        ui.bulkExpiry.setOnClickListener {
            val ids = selected.toList()
            if (!busy && ids.isNotEmpty()) ExpiryPicker.show(this, null) { timestamp ->
                confirmOperation(ids, timestamp, false)
            }
        }
        ui.bulkDelete.setOnClickListener {
            if (!busy && selected.isNotEmpty()) confirmOperation(selected.toList(), null, true)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                repository.observeCodes(type).collect { rows ->
                    val scope = requireArguments().getLongArray("scopeIds")?.toSet()
                    cards = rows.filter { it.status == CardStatus.UNUSED && (scope == null || it.id in scope) }
                    val stillEligible = cards.mapTo(HashSet()) { it.id }
                    if (selected.retainAll(stillEligible)) ui.bulkMessage.text = "部分卡密状态已变化，已取消其选择"
                    ui.bulkList.adapter = object : ArrayAdapter<CardCode>(requireContext(), android.R.layout.simple_list_item_multiple_choice, cards) {
                        override fun getView(position: Int, recycled: View?, parent: ViewGroup): View {
                            val row = super.getView(position, recycled, parent) as CheckedTextView
                            val card = getItem(position)!!
                            row.text = "${card.code}\n${CardExpiry.label(card.expiresAt)}" +
                                (card.expiresAt?.let { " · ${ExpiryText.format(it)}" } ?: "")
                            row.textSize = 14f
                            row.isSingleLine = false
                            row.maxLines = 4
                            row.minHeight = (80 * resources.displayMetrics.density).toInt()
                            row.setTextColor(ContextCompat.getColor(context,
                                if (CardExpiry.isExpired(card.expiresAt) || CardExpiry.isSoon(card.expiresAt)) R.color.amber_text else R.color.text_primary))
                            return row
                        }
                    }
                    syncSelection()
                }
            }
        }
        syncSelection()
    }

    private fun syncSelection() {
        val b = _binding ?: return
        b.bulkList.clearChoices()
        cards.forEachIndexed { index, card -> b.bulkList.setItemChecked(index, card.id in selected) }
        b.bulkSummary.text = "已选 ${selected.size} / ${cards.size} 张\n仅打开时当前筛选中的待取出和已过期卡密；待确认发货、已发货不可选。"
        b.bulkExpiry.isEnabled = selected.isNotEmpty() && !busy
        b.bulkDelete.isEnabled = selected.isNotEmpty() && !busy
        b.bulkSelectAll.isEnabled = cards.isNotEmpty() && !busy
        b.bulkSelectAll.text = if (cards.isNotEmpty() && selected.size == cards.size) "取消全选" else "全选"
        b.bulkClose.isEnabled = !busy
        b.bulkList.isEnabled = !busy
        syncSheetHeight()
    }
    /** 弹层高度跟着卡密条数走：少时紧凑，多时最高占屏 72%（含底部操作行）。 */
    private fun syncSheetHeight() {
        val density = resources.displayMetrics.density
        val chrome = (226 * density).toInt()
        val row = (80 * density).toInt()
        val max = (resources.displayMetrics.heightPixels * halfSheetRatio).toInt()
        val min = (340 * density).toInt()
        resizeHalfSheet((chrome + row * cards.size).coerceIn(min, max))
    }
    private fun confirmOperation(ids: List<Long>, timestamp: Long?, delete: Boolean) {
        if (!isAdded || busy) return
        val target = timestamp?.let { ExpiryText.format(it) } ?: "不设有效期"
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(if (delete) "确认删除 ${ids.size} 张卡密？" else "确认修改 ${ids.size} 张卡密？")
            .setMessage(if (delete)
                "类型：$typeName\n仅删除本次选中的待取出/过期卡密。删除后无法撤销；待确认发货、已发货和历史记录不受影响。"
                else "类型：$typeName\n新到期时间：$target\n仅修改本次选中的卡密，其他卡密不变。")
            .setNegativeButton("取消", null)
            .setPositiveButton(if (delete) "确认删除" else "确认修改") { _, _ ->
                busy = true; syncSelection()
                viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        val count = if (delete) repository.bulkDeleteCodes(type, ids)
                            else repository.bulkUpdateExpiry(type, ids, timestamp)
                        selected.removeAll(ids.toSet())
                        ui.bulkMessage.text = if (delete) "已删除 $count 张卡密" else "已修改 $count 张卡密的有效期"
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { _binding?.bulkMessage?.text = e.message ?: "操作失败，请重新选择后重试" }
                    finally { busy = false; syncSelection() }
                }
            }.show()
    }
    override fun onSaveInstanceState(state: Bundle) {
        state.putLongArray("selection", selected.toLongArray())
        super.onSaveInstanceState(state)
    }
    override fun onDestroyView() { _binding = null; super.onDestroyView() }
    companion object {
        fun newInstance(type: String, name: String) = InventoryBulkDialog().apply {
            arguments = Bundle().apply { putString("type", type); putString("name", name) }
        }
    }
}
