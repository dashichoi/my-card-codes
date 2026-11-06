package com.example.cardmanager.ui

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.children
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.MainActivity
import com.example.cardmanager.R
import com.example.cardmanager.data.CardCode
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.databinding.FragmentInventoryBinding
import com.example.cardmanager.ui.adapter.CardCodeAdapter
import com.example.cardmanager.util.CardExpiry
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class InventoryFragment : Fragment(R.layout.fragment_inventory) {

    private var _binding: FragmentInventoryBinding? = null
    private val binding get() = _binding!!

    private val viewModel: InventoryViewModel by lazy {
        ViewModelProvider(this)[InventoryViewModel::class.java]
    }

    private lateinit var adapter: CardCodeAdapter
    private var typeScroller: SelectedTypeScroller? = null

    private val openTxtLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            viewLifecycleOwner.lifecycleScope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        requireContext().contentResolver.openInputStream(uri)
                            ?.bufferedReader(Charsets.UTF_8)
                            ?.use { reader ->
                                val buffer = CharArray(CardImportDialog.MAX_CHARS + 1)
                                var size = 0
                                while (size < buffer.size) {
                                    val read = reader.read(buffer, size, buffer.size - size)
                                    if (read < 0) break
                                    size += read
                                }
                                String(buffer, 0, size)
                            }
                    }.getOrNull()
                }
                if (text.isNullOrBlank()) {
                    showMessage(getString(R.string.inventory_import_file_error))
                } else {
                    showImportDialog(text)
                }
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentInventoryBinding.bind(view)
        typeScroller = SelectedTypeScroller(binding.typeTabScroll, binding.typeTabRow)

        adapter = CardCodeAdapter(
            onClick = ::copyCode,
            onLongClick = { card, anchor -> showCodeMenu(card, anchor) }
        )
        binding.list.layoutManager = LinearLayoutManager(requireContext())
        binding.list.adapter = adapter
        binding.list.itemAnimator = null

        binding.statGenerated.statLabel.setText(R.string.inventory_stat_generated)
        binding.statShipped.statLabel.setText(R.string.inventory_stat_shipped)

        binding.fabImport.setOnClickListener { showImportDialog() }
        binding.btnEmptyPaste.setOnClickListener { showImportDialog() }
        binding.btnImportFile.setOnClickListener { pickTxtFile() }
        binding.btnMore.setOnClickListener { showOverflowMenu(it) }
        binding.btnBulk.setOnClickListener { openBulkManager() }
        childFragmentManager.setFragmentResultListener(CardImportDialog.RESULT, viewLifecycleOwner) { _, result ->
            handleEvent(InventoryEvent.Imported(com.example.cardmanager.repository.ImportOutcome(
                result.getInt("added"), result.getInt("duplicates"), 0, 0)))
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.uiState.collect(::render) }
                launch { CardExpiry.clock().collect(adapter::refreshExpiry) }
                launch { viewModel.events.collect(::handleEvent) }
                launch {
                    (requireActivity().application as CardManagerApp).prefs.namesChanged.collect {
                        if (_binding != null) render(viewModel.uiState.value)
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.list.adapter = null
        _binding = null
        typeScroller = null
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && _binding != null) {
            viewModel.selectType((requireActivity().application as CardManagerApp).prefs.selectedType)
            binding.typeTabRow.post { if (_binding != null) revealType(true) }
        }
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null && !isHidden) revealType(true)
    }

    private fun revealType(force: Boolean = false) {
        val state = viewModel.uiState.value
        typeScroller?.reveal(state.type, state.types.map { it.key }, force)
    }

    fun selectType(type: String) {
        viewModel.selectType(type)
    }

    private fun render(state: InventoryUiState) {
        // 类型 tab 横向滚动，数量动态
        val row = binding.typeTabRow
        val keys = state.types.map { it.key }
        val rebuild = row.children.map { it.tag as? String }.toList() != keys
        if (rebuild) row.removeAllViews()
        val density = resources.displayMetrics.density
        val context = requireContext()
        if (rebuild) state.types.forEach { entity ->
            val tab = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                tag = entity.key
                gravity = android.view.Gravity.CENTER
                minimumHeight = (48 * density).toInt()
                setPadding((16 * density).toInt(), (8 * density).toInt(), (16 * density).toInt(), 0)
                val tv = android.util.TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
                foreground = ContextCompat.getDrawable(context, tv.resourceId)
                setBackgroundResource(R.drawable.bg_type_tab)
                isClickable = true
                isFocusable = true
                setOnClickListener { viewModel.selectType(entity.key) }
            }
            val selected = entity.key == state.type

            val titleRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            val title = TextView(context).apply {
                text = entity.name
                textSize = 18f
                maxWidth = (200 * density).toInt()
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(
                    context, if (selected) R.color.brand_deep else R.color.text_primary))
            }
            val count = TextView(context).apply {
                text = state.total(entity.key).toString()
                textSize = 11f
                typeface = android.graphics.Typeface.MONOSPACE
                setTextColor(ContextCompat.getColor(
                    context, if (selected) R.color.brand_text_muted else R.color.text_secondary))
                setPadding((5 * density).toInt(), 0, 0, 0)
            }
            titleRow.addView(title)
            titleRow.addView(count)

            val indicator = View(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, (2.5 * density).toInt()
                ).apply { topMargin = (8 * density).toInt() }
                setBackgroundResource(R.drawable.bg_tab_indicator)
                visibility = if (selected) View.VISIBLE else View.INVISIBLE
            }

            tab.addView(titleRow)
            tab.addView(indicator)
            row.addView(tab)
        }

        state.types.forEachIndexed { index, entity ->
            val tab = row.getChildAt(index) as LinearLayout
            val titleRow = tab.getChildAt(0) as LinearLayout
            val selected = entity.key == state.type
            tab.isSelected = selected
            (titleRow.getChildAt(0) as TextView).apply {
                text = entity.name
                setTextColor(ContextCompat.getColor(context,
                    if (selected) R.color.brand_deep else R.color.text_primary))
            }
            (titleRow.getChildAt(1) as TextView).apply {
                text = state.total(entity.key).toString()
                setTextColor(ContextCompat.getColor(context,
                    if (selected) R.color.brand_text_muted else R.color.text_secondary))
            }
            tab.getChildAt(1).visibility = if (selected) View.VISIBLE else View.INVISIBLE
        }
        typeScroller?.reveal(state.type, keys)

        binding.statUnused.statNumber.text = state.count(state.type, CardStatus.UNUSED).toString()
        binding.statGenerated.statNumber.text = state.count(state.type, CardStatus.GENERATED).toString()
        binding.statShipped.statNumber.text = state.count(state.type, CardStatus.SHIPPED).toString()
        binding.statGenerated.statNumber.setTextColor(
            ContextCompat.getColor(requireContext(), R.color.status_generated_text)
        )
        binding.statShipped.statNumber.setTextColor(
            ContextCompat.getColor(requireContext(), R.color.status_shipped_text)
        )

        val totalAll = state.types.sumOf { state.total(it.key) }
        binding.subtitle.text = if (totalAll == 0) {
            getString(R.string.inventory_subtitle_empty)
        } else {
            val expired = state.count(state.type, CardStatus.EXPIRED)
            getString(R.string.inventory_subtitle_total, totalAll) +
                if (expired > 0) " · 本类型已过期 ${expired} 张" else ""
        }

        adapter.submitList(state.codes)
        val empty = state.codes.isEmpty()
        binding.emptyState.isVisible = empty
        binding.listCard.isVisible = !empty
        binding.fabImport.isVisible = !empty
        binding.emptyTitle.text = getString(
            R.string.inventory_empty_title,
            state.typeName(state.type).ifBlank { state.type }
        )
    }

    private fun showImportDialog(fileText: String? = null) {
        val state = viewModel.uiState.value
        if (state.type.isBlank()) { showMessage("请先选择卡密类型"); return }
        if (fileText != null && fileText.length > CardImportDialog.MAX_CHARS) {
            showMessage("TXT 过大，请分批导入，每批最多 ${CardImportDialog.MAX_CHARS} 个字符")
            return
        }
        if (childFragmentManager.findFragmentByTag("card-import") == null) {
            CardImportDialog.newInstance(state.type, state.typeName(state.type), fileText)
                .show(childFragmentManager, "card-import")
        }
    }

    private fun pickTxtFile() {
        openTxtLauncher.launch(arrayOf("text/plain", "text/*", "application/octet-stream"))
    }

    private fun showCodeMenu(card: CardCode, anchor: View) {
        PopupMenu(requireContext(), anchor).apply {
            menu.add(0, MENU_COPY, 0, R.string.copy)
            if (card.status == CardStatus.UNUSED && !CardExpiry.isExpired(card.expiresAt)) {
                menu.add(0, MENU_USE_CARD, 1, "用这张发货")
            }
            if (card.status == CardStatus.GENERATED) menu.add(0, MENU_MARK_SHIPPED, 1, "标记已发货")
            menu.add(0, MENU_EXPIRY, 1, "设置有效期")
            menu.add(0, MENU_DELETE, 2, R.string.delete)
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    MENU_COPY -> copyCode(card)
                    MENU_USE_CARD -> (activity as? MainActivity)?.openDelivery(card.type, card.id)
                    MENU_MARK_SHIPPED -> MaterialAlertDialogBuilder(requireContext())
                        .setTitle("确认这张卡密已发货？")
                        .setMessage("卡密：${card.code}\n请确认已经发送给客户。本操作更新现有发货记录，不会再取一张卡。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("确认已发货") { _, _ -> viewModel.markCardShipped(card.id) }.show()
                    MENU_EXPIRY -> chooseExpiry(card.expiresAt) { viewModel.updateExpiry(card.id, it) }
                    MENU_DELETE -> confirmDelete(card)
                }
                true
            }
        }.show()
    }

    private fun copyCode(card: CardCode) {
        if (CardExpiry.isExpired(card.expiresAt)) {
            showMessage("该卡密已过期，未复制")
            return
        }
        requireContext().copyToClipboard("卡密", card.code)
        showMessage(getString(R.string.code_copied))
    }

    private fun chooseExpiry(current: Long?, onPicked: (Long?) -> Unit) =
        ExpiryPicker.show(this, current, onPicked)

    private fun confirmDelete(card: CardCode) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.inventory_delete_title)
            .setMessage(getString(R.string.inventory_delete_message, card.code))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ -> viewModel.deleteCode(card.id) }
            .show()
    }

    private fun openBulkManager() {
        val state = viewModel.uiState.value
        if (state.type.isBlank()) showMessage("请先选择卡密类型")
        else if (childFragmentManager.findFragmentByTag("inventory-bulk") == null) {
            InventoryBulkDialog.newInstance(state.type, state.typeName(state.type))
                .show(childFragmentManager, "inventory-bulk")
        }
    }

    private fun showOverflowMenu(anchor: View) {
        val state = viewModel.uiState.value
        PopupMenu(requireContext(), anchor).apply {
            menu.add(0, MENU_BULK, 0, "批量管理")
            menu.add(0, MENU_IMPORT_TXT, 1, R.string.inventory_import_file)
            menu.add(0, MENU_CLEAR_UNUSED, 1,
                getString(R.string.inventory_clear_unused, state.typeName(state.type)))
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    MENU_BULK -> openBulkManager()
                    MENU_IMPORT_TXT -> pickTxtFile()
                    MENU_CLEAR_UNUSED -> confirmClearUnused()
                }
                true
            }
        }.show()
    }

    private fun confirmClearUnused() {
        val state = viewModel.uiState.value
        val count = state.count(state.type, CardStatus.UNUSED)
        if (count == 0) {
            showMessage(getString(R.string.inventory_clear_done, 0))
            return
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.inventory_clear_confirm_title)
            .setMessage(getString(
                R.string.inventory_clear_confirm_message,
                state.typeName(state.type), count))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.confirm) { _, _ -> viewModel.clearUnused() }
            .show()
    }

    private fun handleEvent(event: InventoryEvent) {
        when (event) {
            is InventoryEvent.Imported -> {
                val outcome = event.outcome
                if (outcome.added == 0) {
                    showMessage(getString(R.string.import_nothing))
                } else {
                    showMessage(getString(R.string.import_done, outcome.added, outcome.duplicates))
                    binding.list.scrollToPosition(0)
                }
            }
            is InventoryEvent.Message -> showMessage(event.text)
        }
    }

    private fun showMessage(message: String) {
        (activity as? MainActivity)?.showMessage(message)
    }

    private companion object {
        const val MENU_COPY = 1
        const val MENU_DELETE = 2
        const val MENU_IMPORT_TXT = 3
        const val MENU_CLEAR_UNUSED = 4
        const val MENU_EXPIRY = 5
        const val MENU_BULK = 6
        const val MENU_USE_CARD = 7
        const val MENU_MARK_SHIPPED = 8
    }
}
