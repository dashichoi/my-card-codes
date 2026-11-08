package com.example.cardmanager.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckedTextView
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.R
import com.example.cardmanager.data.CardCode
import com.example.cardmanager.databinding.DialogCardChoiceBinding
import com.example.cardmanager.util.CardExpiry
import com.example.cardmanager.util.ExpiryText
import kotlinx.coroutines.launch

class CardChoiceDialog : InventoryFullscreenDialog() {
    private var _binding: DialogCardChoiceBinding? = null
    private val ui get() = _binding!!
    private var all = emptyList<CardCode>()
    private var shown = emptyList<CardCode>()
    /** 底部半屏列表弹层，与导入卡密 / 选择类型一致。 */
    override val halfSheetRatio: Float = 0.66f
    override val halfSheetFillHeight: Boolean = true
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        DialogCardChoiceBinding.inflate(inflater, container, false).also { _binding = it }.root
    override fun onViewCreated(view: View, state: Bundle?) {
        applyBottomInsets(view)
        ui.choiceTitle.text = "选择卡密 · ${requireArguments().getString("name")}"
        ui.choiceClose.setOnClickListener { dismiss() }
        ui.choiceAutomatic.setOnClickListener { choose(null) }
        ui.choiceSearch.doAfterTextChanged { renderList() }
        ui.choiceList.setOnItemClickListener { _, _, index, _ -> shown.getOrNull(index)?.let { choose(it.id) } }
        val repo = (requireActivity().application as CardManagerApp).repository
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                repo.observeAvailableCodes(requireArguments().getString("type")!!).collect {
                    all = it; renderList()
                }
            }
        }
    }
    private fun renderList() {
        val b = _binding ?: return
        val query = b.choiceSearch.text.toString().trim()
        shown = all.filter { it.code.contains(query, ignoreCase = true) }
        b.choiceHint.text = "${shown.size} 张可选 · 只显示待取出且未过期的卡密\n选择只切换预览，确认发货才扣库存。"
        b.choiceList.adapter = object : ArrayAdapter<CardCode>(requireContext(), android.R.layout.simple_list_item_single_choice, shown) {
            override fun getView(position: Int, recycled: View?, parent: ViewGroup): View {
                val row = super.getView(position, recycled, parent) as CheckedTextView
                val card = getItem(position)!!
                row.text = "${card.code}\n" + (card.expiresAt?.let { "${CardExpiry.label(it)} · ${ExpiryText.format(it)}" } ?: "不设有效期")
                row.isSingleLine = false; row.maxLines = 4; row.textSize = 14f
                row.minHeight = (80 * resources.displayMetrics.density).toInt()
                row.setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                return row
            }
        }
        val chosen = requireArguments().getLong("selected", -1)
        val selectedIndex = shown.indexOfFirst { it.id == chosen }
        if (selectedIndex >= 0) b.choiceList.setItemChecked(selectedIndex, true)
        syncSheetHeight()
    }
    /** 弹层高度跟着卡密条数走：少时紧凑，多时最高占屏 66%。 */
    private fun syncSheetHeight() {
        val density = resources.displayMetrics.density
        val header = (220 * density).toInt()
        val row = (86 * density).toInt()
        val max = (resources.displayMetrics.heightPixels * halfSheetRatio).toInt()
        val min = (320 * density).toInt()
        resizeHalfSheet((header + row * shown.size).coerceIn(min, max))
    }
    private fun choose(id: Long?) {
        parentFragmentManager.setFragmentResult(RESULT, Bundle().apply {
            putString("type", requireArguments().getString("type"))
            id?.let { putLong("card", it) }
        })
        dismiss()
    }
    override fun onDestroyView() { _binding = null; super.onDestroyView() }
    companion object {
        const val RESULT = "card-choice-result"
        fun newInstance(type: String, name: String, selected: Long?) = CardChoiceDialog().apply {
            arguments = Bundle().apply {
                putString("type", type); putString("name", name); selected?.let { putLong("selected", it) }
            }
        }
    }
}
