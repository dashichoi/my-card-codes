package com.example.cardmanager.ui

import android.os.Bundle
import android.content.res.Configuration
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.children
import androidx.core.widget.doAfterTextChanged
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
import com.example.cardmanager.util.ExpiryText
import com.example.cardmanager.util.Formatters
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
    private var filterDialog: AlertDialog? = null
    private val compact: Boolean get() = resources.configuration.let {
        it.orientation == Configuration.ORIENTATION_LANDSCAPE || (it.screenHeightDp < 650 && it.fontScale > 1.15f)
    }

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
        binding.btnImportFile.isVisible = false // TXT remains in the overflow menu.
        (binding.btnBulk.parent as ViewGroup).removeView(binding.btnBulk)
        binding.advancedFilters.addView(binding.btnBulk)
        binding.btnBulk.textSize = 13f
        listOf("" to "全部", CardStatus.UNUSED to "待取出", CardStatus.GENERATED to "待确认", CardStatus.SHIPPED to "已发货", CardStatus.EXPIRED to "过期").forEach { (key, label) ->
            binding.statusPills.addView(com.google.android.material.button.MaterialButton(requireContext()).apply {
                tag = key
                text = label
                textSize = 12f
                minWidth = 0
                minimumWidth = 0
                insetTop = (5 * resources.displayMetrics.density).toInt()
                insetBottom = insetTop
                cornerRadius = (24 * resources.displayMetrics.density).toInt()
                setPadding((12 * resources.displayMetrics.density).toInt(), 0, (12 * resources.displayMetrics.density).toInt(), 0)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (48 * resources.displayMetrics.density).toInt()).apply { marginEnd = (5 * resources.displayMetrics.density).toInt() }
                setOnClickListener { viewModel.filter(status = key) }
            })
        }
        childFragmentManager.setFragmentResultListener(TypePickerDialog.RESULT, viewLifecycleOwner) { _, result ->
            val selected = result.getString("type") ?: return@setFragmentResultListener
            if (selected != viewModel.uiState.value.type) viewModel.selectType(selected)
        }
        binding.typePicker.setOnClickListener {
            if (childFragmentManager.findFragmentByTag("type-picker") == null) {
                TypePickerDialog.newInstance(viewModel.uiState.value.type).show(childFragmentManager, "type-picker")
            }
        }
        if (compact) {
            binding.subtitle.isVisible = false
            binding.resultSummary.isVisible = false
            binding.filterPanel.isVisible = false
            binding.btnImportFile.isVisible = false
            binding.btnFilters.isVisible = true
            binding.inventoryTitle.textSize = 22f
            binding.inventoryHeader.setPadding(binding.inventoryHeader.paddingLeft, 0, binding.inventoryHeader.paddingRight, 0)
            binding.fabImport.layoutParams = binding.fabImport.layoutParams.apply { height = (48 * resources.displayMetrics.density).toInt() }
            binding.btnEmptyPaste.isVisible = false
        }
        binding.btnFilters.setOnClickListener { showCompactFilters() }

        adapter = CardCodeAdapter(
            onClick = ::showCardDetail,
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
        binding.searchInput.setText(viewModel.searchQuery)
        binding.searchInput.doAfterTextChanged { viewModel.filter(query = it?.toString().orEmpty()) }
        binding.filterStatus.setOnClickListener { anchor ->
            chooseFilter(anchor, listOf("" to "全部状态", CardStatus.UNUSED to "待取出", CardStatus.GENERATED to "待确认发货", CardStatus.SHIPPED to "已发货", CardStatus.EXPIRED to "已过期")) { viewModel.filter(status = it) }
        }
        binding.filterExpiry.setOnClickListener { anchor ->
            chooseFilter(anchor, listOf("" to "全部有效期", "valid" to "未过期", "soon" to "24 小时内到期", "expired" to "已过期", "none" to "不设期限")) { viewModel.filter(expiry = it) }
        }
        binding.filterBatch.setOnClickListener { showBatchFilter(it) }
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
        filterDialog?.dismiss()
        filterDialog = null
        super.onDestroyView()
        binding.list.adapter = null
        _binding = null
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && _binding != null) {
            viewModel.syncSelectedTypeFromPrefs()
        }
    }

    fun selectType(type: String) {
        viewModel.selectType(type)
    }

    private fun render(state: InventoryUiState) {
        val activeFilters = listOf(state.filter.query, state.filter.status, state.filter.expiry, state.filter.batch).count { it.isNotBlank() }
        binding.btnFilters.text = if (activeFilters == 0) "搜索 / 筛选" else "筛选 ($activeFilters)"
        binding.typePicker.bind(state.typeName(state.type), state.count(state.type, CardStatus.UNUSED))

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

        binding.filterStatus.text = (when (state.filter.status) {
            CardStatus.GENERATED -> "待确认发货"
            CardStatus.EXPIRED -> "已过期"
            "" -> "全部状态"
            else -> CardStatus.label(state.filter.status)
        }) + " ▾"
        binding.filterExpiry.text = (when (state.filter.expiry) {
            "valid" -> "未过期"; "soon" -> "24 小时内到期"; "expired" -> "已过期"; "none" -> "不设期限"; else -> "全部有效期"
        }) + " ▾"
        binding.filterBatch.text = when (state.filter.batch) { "" -> "按批次 ▾"; InventoryFilter.LEGACY_BATCH -> "未分批 ▾"; else -> "已选批次 ▾" }
        binding.resultSummary.text = "当前类型 ${state.codes.size} 张 · 符合筛选 ${state.matchingCodes.size} 张"
        binding.resultSummary.text = "${state.count(state.type, CardStatus.UNUSED)} 待取出    ${state.count(state.type, CardStatus.GENERATED)} 待确认    ${state.count(state.type, CardStatus.SHIPPED)} 已发货    ${state.count(state.type, CardStatus.EXPIRED)} 过期"
        binding.statusPills.children.forEach { view ->
            val button = view as com.google.android.material.button.MaterialButton
            val key = button.tag as String
            val label = when (key) { CardStatus.UNUSED -> "待取出"; CardStatus.GENERATED -> "待确认"; CardStatus.SHIPPED -> "已发货"; CardStatus.EXPIRED -> "过期"; else -> "全部" }
            button.text = if (key.isEmpty()) label else "$label ${state.count(state.type, key)}"
            button.isSelected = key == state.filter.status
            button.backgroundTintList = ContextCompat.getColorStateList(requireContext(), if (button.isSelected) R.color.brand_solid else R.color.surface_card)
            button.setTextColor(ContextCompat.getColor(requireContext(), if (button.isSelected) R.color.on_primary else R.color.text_secondary))
        }
        adapter.submitList(state.matchingCodes)
        val empty = state.matchingCodes.isEmpty()
        binding.emptyState.isVisible = empty
        binding.listCard.isVisible = !empty
        binding.fabImport.isVisible = true
        binding.emptyTitle.text = getString(
            R.string.inventory_empty_title,
            state.typeName(state.type).ifBlank { state.type }
        )
        if (empty && state.codes.isNotEmpty()) binding.emptyTitle.text = "没有符合当前筛选的卡密"
    }

    private fun chooseFilter(anchor: View, choices: List<Pair<String, String>>, selected: (String) -> Unit) {
        PopupMenu(requireContext(), anchor).apply {
            choices.forEachIndexed { index, pair -> menu.add(0, index, index, pair.second) }
            setOnMenuItemClickListener { selected(choices[it.itemId].first); true }
        }.show()
    }

    /** Reuse the real controls, including their live filters, without consuming the list viewport. */
    private fun showCompactFilters() {
        if (filterDialog != null) return
        val panel = binding.filterPanel
        val parent = panel.parent as ViewGroup
        val index = parent.indexOfChild(panel)
        val params = panel.layoutParams
        parent.removeView(panel)
        panel.isVisible = true
        binding.resultSummary.isVisible = true
        val scroll = ScrollView(requireContext()).apply {
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, 0, pad, pad)
            addView(panel, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        filterDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle("搜索与筛选")
            .setView(scroll)
            .setPositiveButton("完成", null)
            .setNeutralButton("重置全部", null)
            .create().also { dialog ->
                dialog.setOnDismissListener {
                    scroll.removeView(panel)
                    parent.addView(panel, index, params)
                    panel.isVisible = false
                    _binding?.resultSummary?.isVisible = false
                    filterDialog = null
                }
                dialog.show()
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                    viewModel.filter(query = "", status = "", expiry = "", batch = "")
                    binding.searchInput.setText("")
                }
            }
    }

    private fun showBatchFilter(anchor: View) {
        val groups = viewModel.uiState.value.codes.groupBy { it.importBatchId }
            .entries.sortedByDescending { it.value.maxOfOrNull { card -> card.importedAt } ?: 0L }
        val labels = groups.map { (batch, cards) ->
            val title = if (batch == null) "未分批（旧数据）" else "${ExpiryText.format(cards.first().importedAt)} · ${batch.take(6)}"
            val unused = cards.count { it.status == CardStatus.UNUSED }
            val pending = cards.count { it.status == CardStatus.GENERATED }
            (batch ?: InventoryFilter.LEGACY_BATCH) to "$title · 待取出 $unused / 待确认 $pending / 已发货 ${cards.count { it.status == CardStatus.SHIPPED }}"
        }
        chooseFilter(anchor, listOf("" to "全部批次") + labels) { viewModel.filter(batch = it) }
    }

    private fun showCardDetail(card: CardCode) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("卡密详情 · ${viewModel.uiState.value.typeName(card.type)}")
            .setMessage("${card.code}\n\n状态：${if (card.status == CardStatus.UNUSED && CardExpiry.isExpired(card.expiresAt)) "已过期" else if (card.status == CardStatus.GENERATED) "待确认发货" else CardStatus.label(card.status)}\n到期：${card.expiresAt?.let { ExpiryText.format(it) } ?: "不设期限"}\n导入：${ExpiryText.format(card.importedAt)}\n批次：${card.importBatchId ?: "未分批（旧数据）"}")
            .setNegativeButton("关闭", null)
            .setNeutralButton("复制卡密") { _, _ -> copyCode(card) }
            .setPositiveButton("更多操作") { _, _ -> showCodeMenu(card, binding.btnMore) }
            .show()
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
            if (card.status == CardStatus.GENERATED) menu.add(0, MENU_MARK_SHIPPED, 1, "确认已发货")
            if (card.status == CardStatus.SHIPPED || card.status == CardStatus.GENERATED) {
                menu.add(0, MENU_UNDO_DELIVERY, 1, "撤回并放回库存")
            }
            menu.add(0, MENU_EXPIRY, 1, "设置有效期")
            menu.add(0, MENU_DELETE, 2, R.string.delete)
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    MENU_COPY -> copyCode(card)
                    MENU_USE_CARD -> (activity as? MainActivity)?.openDelivery(card.type, card.id)
                    MENU_MARK_SHIPPED -> viewModel.markCardShipped(card.id)
                    MENU_UNDO_DELIVERY -> MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.deliver_undo_title)
                        .setMessage(getString(R.string.deliver_undo_message, card.code))
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.deliver_undo_action) { _, _ -> viewModel.undoCardDelivery(card.id) }
                        .show()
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
            InventoryBulkDialog.newInstance(state.type, state.typeName(state.type)).apply {
                requireArguments().putLongArray("scopeIds", state.matchingCodes.filter { it.status == CardStatus.UNUSED }.map { it.id }.toLongArray())
            }.show(childFragmentManager, "inventory-bulk")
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
        const val MENU_UNDO_DELIVERY = 9
    }
}
