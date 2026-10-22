package com.example.cardmanager.ui

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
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
import com.example.cardmanager.data.CardType
import com.example.cardmanager.data.DeliveryRecord
import com.example.cardmanager.data.DeliveryStatus
import com.example.cardmanager.databinding.DialogRecordDetailBinding
import com.example.cardmanager.databinding.FragmentHistoryBinding
import com.example.cardmanager.ui.adapter.HistoryAdapter
import com.example.cardmanager.ui.adapter.HistoryRow
import com.example.cardmanager.util.Formatters
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class HistoryFragment : Fragment(R.layout.fragment_history) {

    private var _binding: FragmentHistoryBinding? = null
    private val binding get() = _binding!!

    private val viewModel: HistoryViewModel by lazy {
        ViewModelProvider(this)[HistoryViewModel::class.java]
    }
    private lateinit var adapter: HistoryAdapter

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentHistoryBinding.bind(view)

        adapter = HistoryAdapter(onClick = ::showDetail)
        binding.list.layoutManager = LinearLayoutManager(requireContext())
        binding.list.adapter = adapter

        binding.searchInput.doOnTextChanged { text, _, _, _ ->
            viewModel.setQuery(text?.toString().orEmpty())
        }

        binding.chips.setOnCheckedStateChangeListener { _, checkedIds ->
            val filter = when (checkedIds.firstOrNull()) {
                R.id.chipA -> CardType.A
                R.id.chipB -> CardType.B
                else -> null
            }
            viewModel.setTypeFilter(filter)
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
        binding.chipAll.text =
            "${getString(R.string.history_filter_all)} ${state.allCount}"
        binding.chipA.text = "${requireContext().typeName(CardType.A)} ${state.countA}"
        binding.chipB.text = "${requireContext().typeName(CardType.B)} ${state.countB}"

        val rows = buildRows(state.records)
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

    private fun buildRows(records: List<DeliveryRecord>): List<HistoryRow> {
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
                .setMessage(R.string.deliver_confirm_ship_message)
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
