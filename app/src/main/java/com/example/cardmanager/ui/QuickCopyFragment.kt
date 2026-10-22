package com.example.cardmanager.ui

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.view.WindowManager
import androidx.core.view.isVisible
import androidx.core.widget.doOnTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.cardmanager.MainActivity
import com.example.cardmanager.R
import com.example.cardmanager.data.QuickSnippet
import com.example.cardmanager.databinding.DialogQuickEditorBinding
import com.example.cardmanager.databinding.FragmentQuickBinding
import com.example.cardmanager.ui.adapter.QuickSnippetAdapter
import com.example.cardmanager.util.Formatters
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class QuickCopyFragment : Fragment(R.layout.fragment_quick) {

    private var _binding: FragmentQuickBinding? = null
    private val binding get() = _binding!!

    private val viewModel: QuickCopyViewModel by lazy {
        ViewModelProvider(this)[QuickCopyViewModel::class.java]
    }

    private lateinit var adapter: QuickSnippetAdapter

    private var editorDialog: BottomSheetDialog? = null
    private var editorBinding: DialogQuickEditorBinding? = null
    private var editorSnippetId: Long? = null
    private var editorDeleted = false
    private var pendingSaveJob: Job? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentQuickBinding.bind(view)

        adapter = QuickSnippetAdapter(
            onCopy = ::copySnippet,
            onEdit = { openEditor(it) }
        )
        binding.list.layoutManager = LinearLayoutManager(requireContext())
        binding.list.adapter = adapter
        binding.list.itemAnimator = null

        binding.searchInput.doOnTextChanged { text, _, _, _ ->
            viewModel.setQuery(text?.toString().orEmpty())
        }
        binding.fabNew.setOnClickListener { openEditor(null) }
        binding.btnEmptyNew.setOnClickListener { openEditor(null) }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.uiState.collect(::render) }
                launch { viewModel.events.collect(::showMessage) }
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
        pendingSaveJob?.cancel()
        editorDialog?.dismiss()
        editorDialog = null
        editorBinding = null
        binding.list.adapter = null
        _binding = null
        super.onDestroyView()
    }

    private fun render(state: QuickUiState) {
        binding.subtitle.text = if (state.allCount == 0) {
            getString(R.string.quick_subtitle)
        } else {
            getString(R.string.quick_count, state.allCount)
        }

        adapter.submitList(state.items)
        val empty = state.items.isEmpty()
        binding.emptyState.isVisible = empty
        binding.list.isVisible = !empty
        binding.fabNew.isVisible = !empty

        if (empty) {
            val noData = state.allCount == 0
            binding.emptyTitle.text = getString(
                if (noData) R.string.quick_empty_title else R.string.quick_no_result_title
            )
            binding.emptyHint.text = getString(
                if (noData) R.string.quick_empty_hint else R.string.quick_no_result_hint
            )
        }
    }

    private fun copySnippet(snippet: QuickSnippet) {
        if (snippet.content.isBlank()) {
            showMessage(getString(R.string.quick_copy_empty))
            return
        }
        requireContext().copyToClipboard("快捷文案", snippet.content)
        showMessage(getString(R.string.quick_copied, snippet.displayTitle()))
    }

    // ---------- 编辑器：停止输入 500ms 自动保存 ----------

    private fun openEditor(snippet: QuickSnippet?) {
        if (_binding == null) return

        val db = DialogQuickEditorBinding.inflate(layoutInflater)
        val dialog = BottomSheetDialog(requireContext())
        dialog.setContentView(db.root)

        editorBinding = db
        editorDialog = dialog
        editorSnippetId = snippet?.id
        editorDeleted = false

        db.title.setText(
            if (snippet == null) R.string.quick_new_title else R.string.quick_edit_title
        )
        db.inputTitle.setText(snippet?.title.orEmpty())
        db.inputContent.setText(snippet?.content.orEmpty())
        db.btnDelete.isVisible = snippet != null
        db.status.text = if (snippet != null) {
            getString(R.string.quick_autosaved, Formatters.friendlyTime(snippet.updatedAt))
        } else {
            getString(R.string.quick_autosave_hint)
        }

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = scheduleAutoSave()
        }
        db.inputTitle.addTextChangedListener(watcher)
        db.inputContent.addTextChangedListener(watcher)

        db.btnDone.setOnClickListener {
            lifecycleScope.launch { persistEditor() }
            dialog.dismiss()
        }
        db.btnCopy.setOnClickListener {
            val content = db.inputContent.text.toString()
            if (content.isBlank()) {
                showMessage(getString(R.string.quick_copy_empty))
            } else {
                requireContext().copyToClipboard("快捷文案", content)
                showMessage(getString(R.string.copied))
            }
        }
        db.btnDelete.setOnClickListener { confirmDeleteEditor() }

        dialog.setOnShowListener {
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            sheet?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        }
        dialog.setOnDismissListener {
            pendingSaveJob?.cancel()
            val deleted = editorDeleted
            val title = db.inputTitle.text.toString()
            val content = db.inputContent.text.toString()
            val snippetId = editorSnippetId
            if (!deleted && (snippetId != null || title.isNotBlank() || content.isNotBlank())) {
                lifecycleScope.launch { viewModel.save(snippetId, title, content) }
            }
            editorDialog = null
            editorBinding = null
        }
        dialog.window?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        )
        dialog.show()
        db.inputContent.requestFocus()
    }

    private fun scheduleAutoSave() {
        val db = editorBinding ?: return
        db.status.text = getString(R.string.quick_autosaving)
        pendingSaveJob?.cancel()
        pendingSaveJob = lifecycleScope.launch {
            delay(500)
            persistEditor()
        }
    }

    private suspend fun persistEditor() {
        val db = editorBinding ?: return
        val title = db.inputTitle.text.toString()
        val content = db.inputContent.text.toString()
        if (editorSnippetId == null && title.isBlank() && content.isBlank()) return

        val id = viewModel.save(editorSnippetId, title, content)
        if (editorSnippetId == null) {
            editorSnippetId = id
            db.title.setText(R.string.quick_edit_title)
            db.btnDelete.isVisible = true
        }
        db.status.text = getString(
            R.string.quick_autosaved,
            Formatters.clock(System.currentTimeMillis())
        )
    }

    private fun confirmDeleteEditor() {
        val id = editorSnippetId ?: return
        val db = editorBinding ?: return
        val label = db.inputTitle.text.toString().ifBlank {
            db.inputContent.text.toString().lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        }.ifBlank { getString(R.string.quick_empty_title) }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.quick_delete_title)
            .setMessage(getString(R.string.quick_delete_message, label.take(30)))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                editorDeleted = true
                pendingSaveJob?.cancel()
                viewModel.delete(id)
                editorDialog?.dismiss()
            }
            .show()
    }

    private fun showMessage(message: String) {
        (activity as? MainActivity)?.showMessage(message)
    }
}
