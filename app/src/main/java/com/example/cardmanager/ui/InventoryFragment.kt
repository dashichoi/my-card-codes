package com.example.cardmanager.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.PopupMenu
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
import com.example.cardmanager.data.CardType
import com.example.cardmanager.databinding.DialogImportBinding
import com.example.cardmanager.databinding.FragmentInventoryBinding
import com.example.cardmanager.ui.adapter.CardCodeAdapter
import com.example.cardmanager.util.ImportParser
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
                    viewModel.importText(text)
                }
            }
        }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentInventoryBinding.bind(view)

        adapter = CardCodeAdapter(
            onClick = { card ->
                requireContext().copyToClipboard("卡密", card.code)
                showMessage(getString(R.string.code_copied))
            },
            onLongClick = { card, anchor -> showCodeMenu(card, anchor) }
        )
        binding.list.layoutManager = LinearLayoutManager(requireContext())
        binding.list.adapter = adapter
        binding.list.itemAnimator = null

        binding.statGenerated.statLabel.setText(R.string.inventory_stat_generated)
        binding.statShipped.statLabel.setText(R.string.inventory_stat_shipped)

        binding.tabA.setOnClickListener { viewModel.selectType(CardType.A) }
        binding.tabB.setOnClickListener { viewModel.selectType(CardType.B) }
        binding.fabImport.setOnClickListener { showImportDialog() }
        binding.btnEmptyPaste.setOnClickListener { showImportDialog() }
        binding.btnImportFile.setOnClickListener { pickTxtFile() }
        binding.btnMore.setOnClickListener { showOverflowMenu(it) }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.uiState.collect(::render) }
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
        val selectedA = state.type == CardType.A
        styleTab(
            binding.tabAText, binding.tabAIndicator,
            binding.tabACount, state.total(CardType.A), selectedA,
            requireContext().typeName(CardType.A)
        )
        styleTab(
            binding.tabBText, binding.tabBIndicator,
            binding.tabBCount, state.total(CardType.B), !selectedA,
            requireContext().typeName(CardType.B)
        )

        binding.statUnused.statNumber.text = state.count(state.type, CardStatus.UNUSED).toString()
        binding.statGenerated.statNumber.text =
            state.count(state.type, CardStatus.GENERATED).toString()
        binding.statShipped.statNumber.text =
            state.count(state.type, CardStatus.SHIPPED).toString()
        binding.statGenerated.statNumber.setTextColor(
            ContextCompat.getColor(requireContext(), R.color.status_generated_text)
        )
        binding.statShipped.statNumber.setTextColor(
            ContextCompat.getColor(requireContext(), R.color.status_shipped_text)
        )

        val totalAll = state.total(CardType.A) + state.total(CardType.B)
        binding.subtitle.text = if (totalAll == 0) {
            getString(R.string.inventory_subtitle_empty)
        } else {
            getString(R.string.inventory_subtitle_total, totalAll)
        }

        adapter.submitList(state.codes)
        val empty = state.codes.isEmpty()
        binding.emptyState.isVisible = empty
        binding.listCard.isVisible = !empty
        binding.fabImport.isVisible = !empty
        binding.emptyTitle.text = getString(
            R.string.inventory_empty_title,
            requireContext().typeName(state.type)
        )
    }

    private fun styleTab(
        title: android.widget.TextView,
        indicator: View,
        count: android.widget.TextView,
        total: Int,
        selected: Boolean,
        label: String
    ) {
        val context = requireContext()
        title.text = label
        title.setTextColor(
            ContextCompat.getColor(context, if (selected) R.color.text_primary else R.color.text_secondary)
        )
        count.text = total.toString()
        count.setTextColor(
            ContextCompat.getColor(context, if (selected) R.color.brand_text_muted else R.color.text_secondary)
        )
        indicator.isVisible = selected
    }

    private fun showImportDialog() {
        viewLifecycleOwner.lifecycleScope.launch {
            val existing = viewModel.allCodes()
            if (!isAdded) return@launch
            val type = viewModel.uiState.value.type
            val dialogBinding = DialogImportBinding.inflate(layoutInflater)
            dialogBinding.title.text =
                getString(R.string.import_title, requireContext().typeName(type))

            val dialog = MaterialAlertDialogBuilder(requireContext())
                .setView(dialogBinding.root, 0, 0, 0, 0)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(getString(R.string.import_action, 0), null)
                .create()

            dialog.setOnShowListener {
                val positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE)

                fun update() {
                    val parsed = ImportParser.parse(dialogBinding.input.text.toString())
                    val newCount = parsed.codes.count { it !in existing }
                    val duplicates = parsed.totalLines - newCount
                    dialogBinding.counter.text = getString(
                        R.string.import_counter,
                        parsed.totalLines,
                        newCount,
                        duplicates
                    )
                    positive.isEnabled = newCount > 0
                    positive.text = getString(R.string.import_action, newCount)
                }

                update()
                dialogBinding.input.doAfterTextChanged { update() }
                positive.setOnClickListener {
                    val raw = dialogBinding.input.text?.toString().orEmpty()
                    if (raw.isNotBlank()) {
                        viewModel.importText(raw)
                        dialog.dismiss()
                    }
                }
            }

            dialog.setOnDismissListener { }
            dialog.window?.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            )
            dialog.show()
            dialogBinding.input.requestFocus()
        }
    }

    private fun pickTxtFile() {
        openTxtLauncher.launch(arrayOf("text/plain", "text/*", "application/octet-stream"))
    }

    private fun showCodeMenu(card: CardCode, anchor: View) {
        PopupMenu(requireContext(), anchor).apply {
            menu.add(0, MENU_COPY, 0, R.string.copy)
            menu.add(0, MENU_DELETE, 1, R.string.delete)
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    MENU_COPY -> {
                        requireContext().copyToClipboard("卡密", card.code)
                        showMessage(getString(R.string.code_copied))
                    }
                    MENU_DELETE -> confirmDelete(card)
                }
                true
            }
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
        PopupMenu(requireContext(), anchor).apply {
            menu.add(0, MENU_IMPORT_TXT, 0, R.string.inventory_import_file)
            menu.add(
                0, MENU_CLEAR_UNUSED, 1,
                getString(
                    R.string.inventory_clear_unused,
                    requireContext().typeName(viewModel.uiState.value.type)
                )
            )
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
            .setMessage(
                getString(
                    R.string.inventory_clear_confirm_message,
                    requireContext().typeName(state.type),
                    count
                )
            )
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
                    showMessage(
                        getString(R.string.import_done, outcome.added, outcome.duplicates)
                    )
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
    }
}
