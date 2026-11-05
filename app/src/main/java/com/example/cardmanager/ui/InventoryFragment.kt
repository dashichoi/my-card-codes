package com.example.cardmanager.ui

import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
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
import com.example.cardmanager.databinding.DialogImportBinding
import com.example.cardmanager.databinding.FragmentInventoryBinding
import com.example.cardmanager.ui.adapter.CardCodeAdapter
import com.example.cardmanager.util.ImportParser
import com.example.cardmanager.util.CardExpiry
import com.example.cardmanager.util.Formatters
import java.util.Calendar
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

    private val openTxtLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            viewLifecycleOwner.lifecycleScope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        requireContext().contentResolver.openInputStream(uri)
                            ?.bufferedReader(Charsets.UTF_8)
                            ?.use { it.readText() }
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
    }

    fun selectType(type: String) {
        viewModel.selectType(type)
    }

    private fun render(state: InventoryUiState) {
        // 类型 tab 横向滚动，数量动态
        val row = binding.typeTabRow
        row.removeAllViews()
        val density = resources.displayMetrics.density
        val context = requireContext()
        state.types.forEach { entity ->
            val tab = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER
                setPadding((16 * density).toInt(), (8 * density).toInt(), (16 * density).toInt(), 0)
                val tv = android.util.TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
                setBackgroundResource(tv.resourceId)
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
                textSize = 13.5f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(
                    context, if (selected) R.color.text_primary else R.color.text_secondary))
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
                isVisible = selected
            }

            tab.addView(titleRow)
            tab.addView(indicator)
            row.addView(tab)
        }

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
        viewLifecycleOwner.lifecycleScope.launch {
            val existing = viewModel.allCodes()
            if (!isAdded) return@launch
            val state = viewModel.uiState.value
            val type = state.type
            if (type.isBlank()) { showMessage("请先选择卡密类型"); return@launch }
            val typeName = state.typeName(type)
            val dialogBinding = DialogImportBinding.inflate(layoutInflater)
            dialogBinding.title.text = getString(R.string.import_title, typeName)
            dialogBinding.input.isVisible = fileText == null
            if (fileText != null) dialogBinding.importHint.text = "TXT 文件已读取，确认后导入。"
            var expiresAt: Long? = null
            dialogBinding.expiry.setOnClickListener {
                chooseExpiry(expiresAt) {
                    expiresAt = it
                    dialogBinding.expiry.text = if (it == null) "到期时间：不设置" else
                        "到期时间：${Formatters.dateTime(it)}"
                }
            }

            val dialog = MaterialAlertDialogBuilder(requireContext())
                .setView(dialogBinding.root, 0, 0, 0, 0)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(getString(R.string.import_action, 0), null)
                .create()

            dialog.setOnShowListener {
                val positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE)

                fun update() {
                    val parsed = ImportParser.parse(fileText ?: dialogBinding.input.text.toString())
                    val newCount = parsed.codes.count { it !in existing }
                    val duplicates = parsed.totalLines - newCount
                    dialogBinding.counter.text = getString(
                        R.string.import_counter,
                        parsed.totalLines, newCount, duplicates
                    )
                    positive.isEnabled = newCount > 0
                    positive.text = getString(R.string.import_action, newCount)
                }

                update()
                dialogBinding.input.doAfterTextChanged { update() }
                positive.setOnClickListener {
                    val raw = fileText ?: dialogBinding.input.text?.toString().orEmpty()
                    if (raw.isNotBlank()) {
                        if (CardExpiry.isExpired(expiresAt)) {
                            dialogBinding.expiry.text = "到期时间已过，请重新设置"
                            return@setOnClickListener
                        }
                        viewModel.importText(type, raw, expiresAt)
                        dialog.dismiss()
                    }
                }
            }

            dialog.window?.setSoftInputMode(
                (if (fileText == null) WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE else WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN) or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            )
            dialog.show()
            if (fileText == null) dialogBinding.input.requestFocus()
        }
    }

    private fun pickTxtFile() {
        openTxtLauncher.launch(arrayOf("text/plain", "text/*", "application/octet-stream"))
    }

    private fun showCodeMenu(card: CardCode, anchor: View) {
        PopupMenu(requireContext(), anchor).apply {
            menu.add(0, MENU_COPY, 0, R.string.copy)
            menu.add(0, MENU_EXPIRY, 1, "设置有效期")
            menu.add(0, MENU_DELETE, 2, R.string.delete)
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    MENU_COPY -> copyCode(card)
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

    private fun chooseExpiry(current: Long?, onPicked: (Long?) -> Unit) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("设置固定到期时间")
            .setMessage(current?.let { "当前到期时间：${Formatters.dateTime(it)}" } ?: "当前未设置到期时间")
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton("不设有效期") { _, _ -> onPicked(null) }
            .setPositiveButton("选择日期和时间") { _, _ ->
                val selected = Calendar.getInstance().apply {
                    timeInMillis = current?.takeIf { it > System.currentTimeMillis() }
                        ?: System.currentTimeMillis() + 86_400_000
                }
                android.app.DatePickerDialog(requireContext(), { _, year, month, day ->
                    android.app.TimePickerDialog(requireContext(), { _, hour, minute ->
                        selected.set(year, month, day, hour, minute, 0)
                        selected.set(Calendar.MILLISECOND, 0)
                        val timestamp = selected.timeInMillis
                        if (CardExpiry.isExpired(timestamp)) {
                            MaterialAlertDialogBuilder(requireContext())
                                .setMessage("到期时间必须晚于现在。")
                                .setNegativeButton(R.string.cancel, null)
                                .setPositiveButton("重新选择") { _, _ -> chooseExpiry(current, onPicked) }
                                .show()
                        } else onPicked(timestamp)
                    }, selected.get(Calendar.HOUR_OF_DAY), selected.get(Calendar.MINUTE), true).show()
                }, selected.get(Calendar.YEAR), selected.get(Calendar.MONTH), selected.get(Calendar.DAY_OF_MONTH))
                    .apply { datePicker.minDate = System.currentTimeMillis() }.show()
            }.show()
    }

    private fun confirmDelete(card: CardCode) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.inventory_delete_title)
            .setMessage(getString(R.string.inventory_delete_message, card.code))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ -> viewModel.deleteCode(card.id) }
            .show()
    }

    private fun showOverflowMenu(anchor: View) {
        val state = viewModel.uiState.value
        PopupMenu(requireContext(), anchor).apply {
            menu.add(0, MENU_IMPORT_TXT, 0, R.string.inventory_import_file)
            menu.add(0, MENU_CLEAR_UNUSED, 1,
                getString(R.string.inventory_clear_unused, state.typeName(state.type)))
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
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
    }
}
