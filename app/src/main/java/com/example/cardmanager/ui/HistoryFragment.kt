package com.example.cardmanager.ui

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.core.view.isVisible
import androidx.core.widget.doOnTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.MainActivity
import com.example.cardmanager.R
import com.example.cardmanager.data.DeliveryRecord
import com.example.cardmanager.data.DeliveryStatus
import com.example.cardmanager.databinding.DialogRecordDetailBinding
import com.example.cardmanager.databinding.FragmentHistoryBinding
import com.example.cardmanager.ui.adapter.HistoryAdapter
import com.example.cardmanager.ui.adapter.HistoryRow
import com.example.cardmanager.util.Formatters
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class HistoryFragment : Fragment(R.layout.fragment_history) {

    private var _binding: FragmentHistoryBinding? = null
    private val binding get() = _binding!!

    private val viewModel: HistoryViewModel by lazy {
        ViewModelProvider(this)[HistoryViewModel::class.java]
    }
    private lateinit var adapter: HistoryAdapter

    /** chip id → 类型 key，id 动态生成，"全部" 用 View.NO_ID 代替 null。 */
    private val chipTypeKeys = mutableMapOf<Int, String?>()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentHistoryBinding.bind(view)

        adapter = HistoryAdapter(onClick = ::showDetail)
        binding.list.layoutManager = LinearLayoutManager(requireContext())
        binding.list.adapter = adapter

        binding.searchInput.doOnTextChanged { text, _, _, _ ->
            viewModel.setQuery(text?.toString().orEmpty())
        }

        binding.btnContinuePending.setOnClickListener {
            val state = viewModel.uiState.value
            val pending = state.pendingRecords
            if (pending.size == 1) showDetail(pending.first())
            else if (pending.isNotEmpty()) {
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle("选择待确认任务")
                    .setItems(pending.map { "${state.typeNames[it.type] ?: it.type} · ${it.code}" }.toTypedArray()) { _, index ->
                        // Read live state before presenting a task that may have completed elsewhere.
                        viewModel.uiState.value.pendingRecords.firstOrNull { it.id == pending[index].id }?.let(::showDetail)
                    }.setNegativeButton(R.string.cancel, null).show()
            }
        }

        binding.chips.setOnCheckedStateChangeListener { _, checkedIds ->
            val id = checkedIds.firstOrNull()
            viewModel.setTypeFilter(if (id == null) null else chipTypeKeys[id])
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.uiState.collect(::render) }
                launch { viewModel.events.collect { showMessage(it) } }
                launch {
                    (requireActivity().application as CardManagerApp).prefs.namesChanged.collect {
                        if (_binding != null) render(viewModel.uiState.value)
                    }
                }
            }
        }
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (hidden) {
            _binding?.root?.let { root ->
                _binding?.searchInput?.clearFocus()
                (requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                    as? InputMethodManager)?.hideSoftInputFromWindow(root.windowToken, 0)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.list.adapter = null
        _binding = null
    }

    private fun render(state: HistoryUiState) {
        binding.subtitle.text = getString(R.string.history_subtitle, state.allCount)
        binding.pendingBanner.isVisible = state.pendingRecords.isNotEmpty()
        val pendingNames = state.pendingRecords.groupingBy { it.type }.eachCount().entries
            .joinToString("，") { (type, count) -> "${state.typeNames[type] ?: type} $count 条" }
        val pendingTitle = "${state.pendingRecords.size} 条发货待确认"
        binding.pendingSummary.text = android.text.SpannableString("$pendingTitle\n$pendingNames").apply {
            setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, pendingTitle.length,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        // chip 动态生成；数量没变但名字可能变，整体重建最简单可靠
        val group = binding.chips
        group.setOnCheckedStateChangeListener(null)
        group.removeAllViews()
        chipTypeKeys.clear()

        state.chips.forEach { chipData ->
            val chip = Chip(requireContext()).apply {
                id = View.generateViewId()
                text = if (chipData.key.isEmpty()) {
                    "${getString(R.string.history_filter_all)} ${chipData.count}"
                } else {
                    "${chipData.name} ${chipData.count}"
                }
                isCheckable = true
                isCheckedIconVisible = false
                chipMinHeight = (34 * resources.displayMetrics.density)
                setTextColor(resources.getColorStateList(R.color.chip_text_color, null))
                chipBackgroundColor = resources.getColorStateList(R.color.chip_bg_color, null)
                chipStrokeColor = resources.getColorStateList(R.color.chip_stroke_color, null)
                chipStrokeWidth = resources.displayMetrics.density
                textSize = 12f
            }
            chipTypeKeys[chip.id] = chipData.key.ifEmpty { null }
            group.addView(chip)
            val shouldCheck = chipData.key.isEmpty() && state.typeFilter == null ||
                chipData.key.isNotEmpty() && chipData.key == state.typeFilter
            if (shouldCheck) chip.isChecked = true
        }

        group.setOnCheckedStateChangeListener { _, checkedIds ->
            val id = checkedIds.firstOrNull()
            viewModel.setTypeFilter(if (id == null) null else chipTypeKeys[id])
        }

        val rows = buildRows(state.records, state.typeNames)
        adapter.submitList(rows)

        val empty = rows.isEmpty()
        binding.emptyState.isVisible = empty
        binding.list.isVisible = !empty
        if (empty) {
            val noData = state.allCount == 0
            binding.emptyTitle.text = getString(
                if (noData) R.string.history_empty_title else R.string.history_no_result_title
            )
            binding.emptyHint.text = getString(
                if (noData) R.string.history_empty_hint else R.string.history_no_result_hint
            )
        }
    }

    private fun buildRows(records: List<DeliveryRecord>, typeNames: Map<String, String>): List<HistoryRow> {
        val rows = ArrayList<HistoryRow>(records.size + 4)
        var lastGroup: String? = null
        records.forEach { record ->
            val group = Formatters.dateGroup(record.createdAt)
            if (group != lastGroup) {
                rows += HistoryRow.Header(group)
                lastGroup = group
            }
            rows += HistoryRow.Record(record)
        }
        return rows
    }

    private fun showDetail(record: DeliveryRecord) {
        val dialogBinding = DialogRecordDetailBinding.inflate(layoutInflater)
        val dialog = BottomSheetDialog(requireContext())
        dialog.setContentView(dialogBinding.root)

        dialogBinding.code.text = record.code
        StatusStyles.recordStatus(dialogBinding.status, record.status)
        dialogBinding.content.text = record.content

        val created = getString(
            R.string.history_detail_created,
            Formatters.friendlyTime(record.createdAt)
        )
        dialogBinding.createdAt.text = if (record.status == DeliveryStatus.SHIPPED && record.shippedAt != null) {
            "$created · " + getString(
                R.string.history_detail_shipped,
                Formatters.friendlyTime(record.shippedAt)
            )
        } else {
            created
        }

        dialogBinding.btnMarkShipped.isVisible = record.status != DeliveryStatus.SHIPPED
        dialogBinding.btnCopy.setOnClickListener {
            requireContext().copyToClipboard("卡密", record.content)
            showMessage(getString(R.string.copied))
            dialog.dismiss()
        }
        dialogBinding.btnMarkShipped.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.deliver_confirm_ship_title)
                .setMessage(getString(R.string.deliver_confirm_ship_message, record.code))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.deliver_confirm_ship_action) { _, _ ->
                    viewModel.markShipped(record)
                    dialog.dismiss()
                }
                .show()
        }

        dialog.setOnShowListener {
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            sheet?.setBackgroundColor(Color.TRANSPARENT)
        }
        dialog.show()
    }

    private fun showMessage(message: String) {
        (activity as? MainActivity)?.showMessage(message)
    }
}
