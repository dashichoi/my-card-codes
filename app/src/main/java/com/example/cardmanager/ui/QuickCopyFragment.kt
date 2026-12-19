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
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.appcompat.app.AlertDialog
import com.example.cardmanager.MainActivity
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.R
import com.example.cardmanager.data.QuickSnippet
import com.example.cardmanager.databinding.DialogQuickEditorBinding
import com.example.cardmanager.databinding.DialogQuickDetailBinding
import com.example.cardmanager.databinding.FragmentQuickBinding
import com.example.cardmanager.ui.adapter.QuickSnippetAdapter
import com.example.cardmanager.ui.adapter.QuickSnippetSwipeCallback
import com.example.cardmanager.ui.adapter.ImageGalleryAdapter
import com.example.cardmanager.util.ImageNames
import com.example.cardmanager.util.Formatters
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest

class QuickCopyFragment : Fragment(R.layout.fragment_quick) {

    private var _binding: FragmentQuickBinding? = null
    private val binding get() = _binding!!

    private val viewModel: QuickCopyViewModel by lazy {
        ViewModelProvider(this)[QuickCopyViewModel::class.java]
    }

    private lateinit var adapter: QuickSnippetAdapter

    private var editorDialog: BottomSheetDialog? = null
    private var editorBinding: DialogQuickEditorBinding? = null
    private var editorDraft: QuickSnippetDraft? = null
    private var pendingSaveJob: Job? = null
    private var swipeHelper: ItemTouchHelper? = null
    private var detailDialog: AlertDialog? = null
    private var deleteDialog: AlertDialog? = null
    private var editorImages = mutableListOf<String>()
    private var editorImagePins = mutableListOf<String>()
    private var editorGallery: ImageGalleryAdapter? = null
    private val imageStore get() = (requireActivity().application as CardManagerApp).imageStore
    private var imageActions: QuickImageActions? = null
    private val imagePicker = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        onImagesPicked(uris)
    }
    // 没有系统照片选择器的旧手机可通过相册应用选图。
    private val galleryPicker = registerForActivityResult(object : ActivityResultContracts.GetMultipleContents() {
        override fun createIntent(context: android.content.Context, input: String): android.content.Intent =
            android.content.Intent.createChooser(super.createIntent(context, input),
                context.getString(R.string.quick_image_add))
    }) { uris ->
        onImagesPicked(uris)
    }

    private fun onImagesPicked(uris: List<android.net.Uri>) {
        if (uris.isNotEmpty() && _binding != null) {
            if (editorBinding == null) openEditor(null)
            importImages(uris)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentQuickBinding.bind(view)
        imageActions = QuickImageActions(this, imageStore) { text ->
            editorBinding?.inputContent?.let { input ->
                if (input.text.isNotBlank()) input.append("\n\n")
                input.append(text)
            } ?: run { detailDialog?.dismiss(); openEditor(null, text) }
        }

        adapter = QuickSnippetAdapter(
            onOpen = ::showDetail,
            onEdit = { openEditor(it) },
            onPin = viewModel::togglePin,
            onCopy = ::copySnippet
        )
        binding.list.layoutManager = LinearLayoutManager(requireContext())
        binding.list.adapter = adapter
        binding.list.itemAnimator = null
        attachSwipeHelper()

        binding.btnClearSearch.setOnClickListener {
            binding.searchInput.text?.clear()
        }
        binding.searchInput.doOnTextChanged { text, _, _, _ ->
            val value = text?.toString().orEmpty()
            binding.btnClearSearch.isVisible = value.isNotEmpty()
            viewModel.setQuery(value)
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
            imageActions?.close()
            detailDialog?.dismiss()
            deleteDialog?.dismiss()
            _binding?.root?.let { root ->
                _binding?.searchInput?.clearFocus()
                (root.context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                    as? InputMethodManager)?.hideSoftInputFromWindow(root.windowToken, 0)
            }
        }
    }

    override fun onDestroyView() {
        pendingSaveJob?.cancel()
        editorDialog?.dismiss()
        editorDialog = null
        editorBinding = null
        detailDialog?.dismiss()
        deleteDialog?.dismiss()
        imageActions?.close()
        imageActions = null
        swipeHelper?.attachToRecyclerView(null)
        swipeHelper = null
        binding.list.adapter = null
        _binding = null
        super.onDestroyView()
    }

    private fun render(state: QuickUiState) {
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
            snippet.imageNames().firstOrNull()?.let { imageActions?.copy(it); return }
            showMessage(getString(R.string.quick_copy_empty))
            return
        }
        requireContext().copyToClipboard("快捷文案", snippet.content)
        showMessage(getString(R.string.quick_copied, snippet.displayTitle()))
    }

    private fun showDetail(snippet: QuickSnippet) {
        if (_binding == null || detailDialog != null) return
        binding.searchInput.clearFocus()
        (requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
            as? InputMethodManager)?.hideSoftInputFromWindow(binding.root.windowToken, 0)
        val db = DialogQuickDetailBinding.inflate(layoutInflater)
        db.snippetTitle.text = snippet.title
        db.snippetTitle.isVisible = snippet.title.isNotBlank()
        db.updatedAt.text = getString(R.string.quick_updated, Formatters.friendlyTime(snippet.updatedAt))
        db.content.text = snippet.content.ifBlank { getString(R.string.quick_detail_empty) }
        db.content.isVisible = snippet.content.isNotBlank() || snippet.imageNames().isEmpty()
        val images = snippet.imageNames()
        val store = imageStore
        store.pin(images)
        db.imageCount.isVisible = images.isNotEmpty()
        db.imageCount.text = getString(R.string.quick_image_count, images.size)
        db.images.isVisible = images.isNotEmpty()
        db.images.layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        db.images.adapter = newGallery().also { it.submit(images) }
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.quick_detail_title)
            .setView(db.root)
            .setNegativeButton(R.string.close, null)
            .setNeutralButton(R.string.quick_edit) { _, _ -> openEditor(snippet) }
            .setPositiveButton(if (snippet.content.isBlank() && images.isNotEmpty()) R.string.quick_image_copy_first else R.string.quick_copy) { _, _ -> copySnippet(snippet) }
            .create()
        detailDialog = dialog
        dialog.setOnDismissListener { detailDialog = null; store.unpin(images); db.images.adapter = null }
        dialog.show()
    }

    private fun confirmDeleteSnippet(snippet: QuickSnippet) {
        if (_binding == null || deleteDialog != null) return
        deleteDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.quick_delete_title)
            .setMessage(getString(R.string.quick_delete_message, snippet.displayTitle().take(30)))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ -> viewModel.delete(QuickSnippetDraft(snippet)) }
            .create().also { dialog ->
                dialog.setOnDismissListener {
                    deleteDialog = null
                    val list = _binding?.list
                    // ItemTouchHelper keeps completed swipes translated until its recovery state is cleared.
                    // Reattach after the dialog closes so cancel/back restores rows without item animations.
                    list?.post { if (_binding?.list === list) attachSwipeHelper() }
                }
                dialog.show()
            }
    }

    private fun attachSwipeHelper() {
        val list = _binding?.list ?: return
        swipeHelper?.attachToRecyclerView(null)
        swipeHelper = ItemTouchHelper(QuickSnippetSwipeCallback(adapter, ::confirmDeleteSnippet)).also {
            it.attachToRecyclerView(list)
        }
    }

    // ---------- 编辑器：停止输入 500ms 自动保存 ----------

    private fun openEditor(snippet: QuickSnippet?, initialText: String? = null) {
        if (_binding == null) return
        if (editorDialog != null) return

        val db = DialogQuickEditorBinding.inflate(layoutInflater)
        val dialog = BottomSheetDialog(requireContext())
        dialog.setContentView(db.root)
        val draft = QuickSnippetDraft(snippet)
        var deleted = false
        val store = imageStore
        val images = snippet?.imageNames().orEmpty().toMutableList()
        val pins = images.toMutableList()
        store.pin(pins)
        editorImages = images
        editorImagePins = pins
        db.images.layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        editorGallery = newGallery { name ->
            images.remove(name)
            updateEditorImages(db, images)
            scheduleAutoSave()
        }
        db.images.adapter = editorGallery
        updateEditorImages(db, images)
        db.btnAddImages.setOnClickListener {
            hideEditorKeyboard()
            if (ActivityResultContracts.PickVisualMedia.isPhotoPickerAvailable(requireContext())) {
                imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            } else {
                galleryPicker.launch("image/*")
            }
        }

        editorBinding = db
        editorDialog = dialog
        editorDraft = draft

        db.title.setText(
            if (snippet == null) R.string.quick_new_title else R.string.quick_edit_title
        )
        db.inputTitle.setText(snippet?.title.orEmpty())
        db.inputContent.setText(initialText ?: snippet?.content.orEmpty())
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
            pendingSaveJob?.cancel()
            db.btnDone.isEnabled = false
            lifecycleScope.launch {
                if (persistEditor(db, draft)) dialog.dismiss()
                else db.btnDone.isEnabled = true
            }
        }
        db.btnDelete.setOnClickListener {
            confirmDeleteEditor(draft) {
                deleted = true
                pendingSaveJob?.cancel()
                viewModel.delete(draft)
                dialog.dismiss()
            }
        }

        dialog.setOnShowListener {
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            sheet?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
            dialog.behavior.skipCollapsed = true
            db.inputContent.requestFocus()
            db.inputContent.post {
                (db.inputContent.context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                    as? InputMethodManager)?.showSoftInput(db.inputContent, InputMethodManager.SHOW_IMPLICIT)
            }
        }
        dialog.setOnDismissListener {
            pendingSaveJob?.cancel()
            val title = db.inputTitle.text.toString()
            val content = db.inputContent.text.toString()
            if (!deleted) {
                viewModel.save(draft, title, content, ImageNames.encode(images)).invokeOnCompletion {
                    store.unpin(pins.toList())
                    viewModel.cleanImages()
                }
            } else {
                store.unpin(pins.toList())
            }
            db.images.adapter = null
            editorDialog = null
            editorBinding = null
            editorDraft = null
            editorGallery = null
        }
        dialog.window?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        )
        dialog.show()
        if (!initialText.isNullOrBlank()) scheduleAutoSave()
    }

    private fun scheduleAutoSave() {
        val db = editorBinding ?: return
        val draft = editorDraft ?: return
        db.status.text = getString(R.string.quick_autosaving)
        pendingSaveJob?.cancel()
        pendingSaveJob = lifecycleScope.launch {
            delay(500)
            persistEditor(db, draft)
        }
    }

    private suspend fun persistEditor(db: DialogQuickEditorBinding, draft: QuickSnippetDraft): Boolean {
        val title = db.inputTitle.text.toString()
        val content = db.inputContent.text.toString()
        return try {
            val id = viewModel.save(draft, title, content, ImageNames.encode(editorImages)).await()
            if (editorBinding === db && id != null) {
                db.title.setText(R.string.quick_edit_title)
                db.btnDelete.isVisible = true
                db.status.text = getString(R.string.quick_autosaved, Formatters.clock(System.currentTimeMillis()))
            }
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            db.status.setText(R.string.quick_save_failed)
            false
        }
    }

    private fun hideEditorKeyboard() {
        val root = editorBinding?.root ?: return
        root.findFocus()?.clearFocus()
        (root.context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.hideSoftInputFromWindow(root.windowToken, 0)
        editorDialog?.window?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }

    private fun newGallery(onRemove: ((String) -> Unit)? = null) = ImageGalleryAdapter(
        imageStore, { hideEditorKeyboard(); imageActions?.preview(it) }, { imageActions?.recognize(it) },
        { imageActions?.copy(it) }, onRemove
    )

    private fun updateEditorImages(db: DialogQuickEditorBinding, images: List<String>) {
        db.imageCount.text = if (images.isEmpty()) getString(R.string.quick_image_limit_hint)
            else getString(R.string.quick_image_count, images.size)
        db.images.isVisible = images.isNotEmpty()
        editorGallery?.submit(images)
    }

    private fun importImages(uris: List<android.net.Uri>) {
        val db = editorBinding ?: return
        val dialog = editorDialog ?: return
        val draft = editorDraft ?: return
        val images = editorImages
        val pins = editorImagePins
        val store = imageStore
        val added = mutableListOf<String>()
        var transferred = false
        db.status.setText(R.string.quick_image_importing)
        db.btnDone.isEnabled = false
        db.btnAddImages.isEnabled = false
        db.btnDelete.isEnabled = false
        dialog.setCancelable(false)
        viewLifecycleOwner.lifecycleScope.launch {
            var failures = 0
            try {
                withContext(Dispatchers.IO + NonCancellable) {
                    uris.forEach { uri ->
                        try { added += store.import(uri) } catch (e: Exception) { failures++ }
                    }
                }
                if (editorBinding === db) {
                    pins.addAll(added)
                    images.addAll(added.filter { it !in images }.distinct())
                    transferred = true
                    updateEditorImages(db, images)
                    persistEditor(db, draft)
                    if (failures > 0) {
                        showMessage(getString(R.string.quick_image_import_failed))
                        if (added.isEmpty()) db.status.setText(R.string.quick_save_failed)
                    }
                }
            } finally {
                if (!transferred) store.unpin(added)
                dialog.setCancelable(true)
                db.btnDone.isEnabled = true
                db.btnAddImages.isEnabled = true
                db.btnDelete.isEnabled = true
            }
        }
    }

    private fun confirmDeleteEditor(draft: QuickSnippetDraft, onDelete: () -> Unit) {
        if (draft.id == null) return
        val db = editorBinding ?: return
        val label = db.inputTitle.text.toString().ifBlank {
            db.inputContent.text.toString().lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        }.ifBlank { getString(R.string.quick_empty_title) }

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.quick_delete_title)
            .setMessage(getString(R.string.quick_delete_message, label.take(30)))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                onDelete()
            }
            .show()
    }

    private fun showMessage(message: String) {
        (activity as? MainActivity)?.showMessage(message)
    }
}
