package com.example.cardmanager.ui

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
import com.google.android.material.tabs.TabLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class HistoryFragment : Fragment(R.layout.fragment_history) {

    private var _binding: FragmentHistoryBinding? = null
    private val binding get() = _binding!!

    private val viewModel: HistoryViewModel by lazy {
        ViewModelProvider(this)[HistoryViewModel::class.java]
    }
    private lateinit var adapter: HistoryAdapter

    private val compactLayout get() = resources.configuration.screenHeightDp < 650 ||
        (resources.configuration.screenWidthDp < 360 && resources.configuration.fontScale > 1.15f)
    private var syncingFilters = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentHistoryBinding.bind(view)

        adapter = HistoryAdapter(onClick = ::showDetail)
        binding.list.layoutManager = LinearLayoutManager(requireContext())
        binding.list.adapter = adapter
        configureCompactLayout()
        binding.compactFilters.setOnClickListener { showCompactFilters() }

        binding.btnBack.setOnClickListener {
            parentFragmentManager.popBackStack()
        }
        arguments?.getString(ARG_INITIAL_DATE)?.let { name ->
            runCatching { HistoryDateFilter.valueOf(name) }.getOrNull()?.let {
                viewModel.setDateFilter(it)
            }
            arguments?.remove(ARG_INITIAL_DATE)
        }

        binding.searchInput.setText(viewModel.uiState.value.query)
        binding.btnClearSearch.isVisible = viewModel.uiState.value.query.isNotEmpty()
        binding.btnClearSearch.setOnClickListener {
            binding.searchInput.text?.clear()
        }
        binding.searchInput.doOnTextChanged { text, _, _, _ ->
            val value = text?.toString().orEmpty()
            binding.btnClearSearch.isVisible = value.isNotEmpty()
            viewModel.setQuery(value)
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

        listOf("全部记录", "待确认", "已发货").forEach { label ->
            val pill = android.widget.TextView(requireContext()).apply {
                text = label; textSize = 13f; gravity = android.view.Gravity.CENTER
                minimumHeight = (40 * resources.displayMetrics.density).toInt()
                setPadding((12 * resources.displayMetrics.density).toInt(), 0, (12 * resources.displayMetrics.density).toInt(), 0)
            }
            binding.statusTabs.addTab(binding.statusTabs.newTab().setCustomView(pill))
        }
        binding.statusTabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                if (!syncingFilters) viewModel.setStatusFilter(when(tab.position) { 1 -> DeliveryStatus.PENDING; 2 -> DeliveryStatus.SHIPPED; else -> null })
            }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })
        binding.btnDateFilter.setOnClickListener { showCompactFilters() }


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

    private fun configureCompactLayout() {
        val compact = compactLayout
        binding.subtitle.isVisible = !compact
        binding.compactFilters.isVisible = compact
        binding.searchContainer.isVisible = !compact
        binding.statusTabs.isVisible = !compact
        binding.btnDateFilter.isVisible = !compact
        if (compact) {
            binding.historyTitle.textSize = 20f
            binding.historyHeader.setPadding(binding.historyHeader.paddingLeft, 0, binding.historyHeader.paddingRight, 0)
            binding.pendingSummary.maxLines = 1
            val padding = (4 * resources.displayMetrics.density).toInt()
            binding.pendingBanner.setPadding(binding.pendingBanner.paddingLeft, padding, binding.pendingBanner.paddingRight, padding)
            (binding.pendingBanner.layoutParams as android.widget.LinearLayout.LayoutParams).bottomMargin = padding
        }
    }

    private fun showCompactFilters() {
        val context = requireContext()
        val density = resources.displayMetrics.density
        val contents = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding((20 * density).toInt(), 0, (20 * density).toInt(), 0)
        }
        val query = android.widget.EditText(context).apply {
            hint = "搜索卡密、类型或文案"
            contentDescription = hint
            setText(viewModel.uiState.value.query)
            minHeight = (48 * density).toInt()
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            doOnTextChanged { value, _, _, _ ->
                val text = value?.toString().orEmpty()
                // Keep the real view-state owner current when the compact dialog edits the query.
                if (binding.searchInput.text.toString() != text) binding.searchInput.setText(text)
                viewModel.setQuery(text)
            }
        }
        contents.addView(query)
        fun option(label: String, choose: (android.widget.Button) -> Unit) = android.widget.Button(context).apply {
            text = label; isAllCaps = false; minHeight = (48 * density).toInt()
            setOnClickListener { choose(this) }
            contents.addView(this, android.widget.LinearLayout.LayoutParams(-1, -2))
        }
        val state = viewModel.uiState.value
        val statuses = listOf(null, DeliveryStatus.PENDING, DeliveryStatus.SHIPPED)
        val statusLabels = arrayOf("全部记录", "待确认发货", "已发货")
        option("状态：" + statusLabels[statuses.indexOf(state.statusFilter).coerceAtLeast(0)]) { button ->
            MaterialAlertDialogBuilder(context).setTitle("记录状态").setSingleChoiceItems(statusLabels,
                statuses.indexOf(viewModel.uiState.value.statusFilter)) { dialog, index ->
                viewModel.setStatusFilter(statuses[index]); button.text = "状态：" + statusLabels[index]; dialog.dismiss()
            }.setNegativeButton("取消", null).show()
        }
        option("类型：" + (state.typeFilter?.let { state.typeNames[it] } ?: "全部类型")) { button ->
            val choices = viewModel.uiState.value.chips
            val labels = choices.map { it.name.ifEmpty { "全部类型" } + " · ${it.count} 条" }.toTypedArray()
            MaterialAlertDialogBuilder(context).setTitle("记录类型").setSingleChoiceItems(labels,
                choices.indexOfFirst { it.key.ifEmpty { null } == viewModel.uiState.value.typeFilter }) { dialog, index ->
                viewModel.setTypeFilter(choices[index].key.ifEmpty { null }); button.text = "类型：" + choices[index].name.ifEmpty { "全部类型" }; dialog.dismiss()
            }.setNegativeButton("取消", null).show()
        }
        option("日期：" + state.dateFilter.label) { button ->
            val dates = HistoryDateFilter.values()
            MaterialAlertDialogBuilder(context).setTitle("取出日期").setSingleChoiceItems(dates.map { it.label }.toTypedArray(),
                viewModel.uiState.value.dateFilter.ordinal) { dialog, index ->
                viewModel.setDateFilter(dates[index]); button.text = "日期：" + dates[index].label; dialog.dismiss()
            }.setNegativeButton("取消", null).show()
        }
        val scroll = android.widget.ScrollView(context).apply { addView(contents) }
        MaterialAlertDialogBuilder(context).setTitle("搜索与筛选").setView(scroll)
            .setPositiveButton("查看记录", null).setNeutralButton("清除筛选") { _, _ ->
                query.setText(""); binding.searchInput.setText("")
                viewModel.setQuery(""); viewModel.setTypeFilter(null); viewModel.setStatusFilter(null); viewModel.setDateFilter(HistoryDateFilter.ALL)
            }.show()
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
        binding.subtitle.text = "共 ${state.allCount} 条 · 当前筛选 ${state.records.size} 条"
        binding.compactFilters.contentDescription = "搜索与筛选，当前 ${state.records.size} 条记录"
        binding.pendingBanner.isVisible = state.pendingRecords.isNotEmpty()
        val pendingNames = state.pendingRecords.groupingBy { it.type }.eachCount().entries
            .joinToString("，") { (type, count) -> "${state.typeNames[type] ?: type} $count 条" }
        val pendingTitle = "${state.pendingRecords.size} 条发货待确认"
        binding.pendingSummary.text = android.text.SpannableString(if (compactLayout) pendingTitle else "$pendingTitle\n$pendingNames").apply {
            setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, pendingTitle.length,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

        syncingFilters = true
        val selectedStatus = when (state.statusFilter) { DeliveryStatus.PENDING -> 1; DeliveryStatus.SHIPPED -> 2; else -> 0 }
        if (binding.statusTabs.selectedTabPosition != selectedStatus) binding.statusTabs.getTabAt(selectedStatus)?.select()
        binding.btnDateFilter.text = (state.typeFilter?.let { state.typeNames[it] } ?: "全部类型") + " / " + state.dateFilter.label + " ▾"
        for (index in 0 until binding.statusTabs.tabCount) {
            val pill = binding.statusTabs.getTabAt(index)?.customView as? android.widget.TextView ?: continue
            val selected = index == selectedStatus
            pill.text = when (index) { 1 -> "待确认 ${state.pendingRecords.size}"; 2 -> "已发货"; else -> "全部记录" }
            pill.setTextColor(resources.getColor(if (selected) R.color.brand else R.color.text_secondary, null))
            pill.background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = 24 * resources.displayMetrics.density
                setColor(resources.getColor(if (selected) R.color.brand_container else R.color.surface_card, null))
            }
        }
        syncingFilters = false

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
            rows += HistoryRow.Record(record, typeNames[record.type] ?: record.type)
        }
        return rows
    }

    private fun showDetail(record: DeliveryRecord) {
        val dialogBinding = DialogRecordDetailBinding.inflate(layoutInflater)
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setView(dialogBinding.root)
            .create()

        dialogBinding.title.text = viewModel.uiState.value.typeNames[record.type] ?: "发货记录"
        dialogBinding.code.text = record.code
        StatusStyles.recordStatus(dialogBinding.status, record.status)
        dialogBinding.content.text = "当时的发货文案快照\n\n" + record.content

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
        dialogBinding.btnUndoDelivery.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.deliver_undo_title)
                .setMessage(getString(R.string.deliver_undo_message, record.code))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.deliver_undo_action) { _, _ ->
                    viewModel.undoDelivery(record)
                    dialog.dismiss()
                }
                .show()
        }
        dialogBinding.btnCopy.setOnClickListener {
            try {
                requireContext().copyToClipboard("卡密", record.content)
                showMessage(getString(R.string.copied))
                dialog.dismiss()
            } catch (e: Exception) {
                showMessage("复制失败，请重试")
            }
        }
        dialogBinding.btnMarkShipped.setOnClickListener {
            viewModel.markShipped(record)
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun showMessage(message: String) {
        (activity as? MainActivity)?.showMessage(message)
    }

    fun applyInitialDateFilter(date: HistoryDateFilter) {
        viewModel.setDateFilter(date)
    }

    companion object {
        private const val ARG_INITIAL_DATE = "initial_date"
        fun newInstance(initialDate: HistoryDateFilter? = null) = HistoryFragment().apply {
            if (initialDate != null) {
                arguments = Bundle().apply { putString(ARG_INITIAL_DATE, initialDate.name) }
            }
        }
    }
}
