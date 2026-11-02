package com.example.cardmanager.ui

import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.MainActivity
import com.example.cardmanager.R
import com.example.cardmanager.data.CardTemplate
import com.example.cardmanager.data.CardTypeEntity
import com.example.cardmanager.databinding.FragmentTemplateBinding
import com.example.cardmanager.util.TemplateRenderer
import com.example.cardmanager.util.Defaults
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class TemplateFragment : Fragment(R.layout.fragment_template) {

    private var _binding: FragmentTemplateBinding? = null
    private val binding get() = _binding!!

    private val viewModel: TemplateViewModel by lazy {
        ViewModelProvider(this)[TemplateViewModel::class.java]
    }

    private var currentType = ""
    private var baseline: CardTemplate? = null
    /** 记录上次渲染的类型列表，避免每次 uiState 发射都打断正在输入的用户。 */
    private var lastRenderedTypes: List<CardTypeEntity> = emptyList()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentTemplateBinding.bind(view)

        binding.cardTypeNames.setOnClickListener {
            (activity as? MainActivity)?.showTypeManagerDialog()
        }
        binding.btnSave.setOnClickListener { save() }
        binding.btnReset.setOnClickListener { confirmReset() }
        binding.cardBackup.setOnClickListener { (activity as? MainActivity)?.showBackupDialog() }
        binding.btnMore.setOnClickListener { showOverflowMenu(it) }

        binding.tokenCard.setOnClickListener { insertToken(TemplateRenderer.TOKEN_CARD) }
        binding.tokenLink.setOnClickListener { insertToken(TemplateRenderer.TOKEN_LINK) }
        binding.tokenDisclaimer.setOnClickListener { insertToken(TemplateRenderer.TOKEN_DISCLAIMER) }
        binding.tokenDate.setOnClickListener { insertToken(TemplateRenderer.TOKEN_DATE) }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.events.collect { showMessage(it) } }
                launch { viewModel.uiState.collect(::renderState) }
                launch {
                    (requireActivity().application as CardManagerApp).prefs.namesChanged.collect {
                        if (_binding != null) updateTypeNamesRow()
                    }
                }
            }
        }
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (hidden) {
            _binding?.root?.let { root ->
                root.findFocus()?.clearFocus()
                (context?.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                    as? android.view.inputmethod.InputMethodManager)
                    ?.hideSoftInputFromWindow(root.windowToken, 0)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    fun switchType(type: String) {
        if (type == currentType) return
        if (_binding == null) {
            viewModel.selectType(type)
            currentType = type
            return
        }
        requestSwitch(type)
    }

    private fun renderState(state: TemplateUiState) {
        // 类型集合没变就只更新选中态，避免输入被打断
        val typesChanged = state.types.map { it.key to it.name } != lastRenderedTypes.map { it.key to it.name }
        if (typesChanged) {
            // 仅同步未自定义的名称，正文、链接及当前编辑中的其他字段保持原样。
            val oldName = lastRenderedTypes.firstOrNull { it.key == currentType }?.name
            val newName = state.types.firstOrNull { it.key == currentType }?.name
            val base = baseline
            if (oldName != null && newName != null && oldName != newName && base != null &&
                Defaults.isDefaultName(base.name, currentType, oldName)) {
                val syncedName = Defaults.templateName(newName)
                if (binding.inputName.text.toString().trim() == base.name) {
                    binding.inputName.setText(syncedName)
                }
                baseline = base.copy(name = syncedName)
            }
            lastRenderedTypes = state.types
            buildSegments(state)
        } else {
            updateSegmentSelection(state.type)
        }
        updateTypeNamesRow()

        if (state.type.isNotEmpty() && state.type != currentType) {
            currentType = state.type
            load(state.type)
        }
    }

    private fun buildSegments(state: TemplateUiState) {
        val row = binding.segRow
        row.removeAllViews()
        val context = requireContext()
        val density = resources.displayMetrics.density
        state.types.forEachIndexed { index, entity ->
            val selected = entity.key == state.type
            val seg = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                val pad = (14 * density).toInt()
                setPadding(pad, 0, pad, 0)
                minimumHeight = (38 * density).toInt()
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    (38 * density).toInt()
                ).apply { if (index > 0) marginStart = (4 * density).toInt() }
                setBackgroundResource(if (selected) R.drawable.bg_segment_selected else 0)
                isClickable = true
                isFocusable = true
                tag = entity.key
                setOnClickListener { requestSwitch(entity.key) }
            }
            val dot = View(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    (7 * density).toInt(), (7 * density).toInt()
                )
                setBackgroundResource(R.drawable.bg_dot)
                backgroundTintList = ContextCompat.getColorStateList(context, typeAccentRes(entity.key))
            }
            val text = TextView(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = (6 * density).toInt() }
                this.text = entity.name
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(ContextCompat.getColor(
                    context, if (selected) R.color.text_primary else R.color.text_secondary))
            }
            seg.addView(dot)
            seg.addView(text)
            row.addView(seg)
        }
    }

    private fun updateSegmentSelection(selectedType: String) {
        val row = _binding?.segRow ?: return
        val context = context ?: return
        for (i in 0 until row.childCount) {
            val seg = row.getChildAt(i) as? LinearLayout ?: continue
            val key = seg.tag as? String ?: continue
            val selected = key == selectedType
            seg.setBackgroundResource(if (selected) R.drawable.bg_segment_selected else 0)
            val text = seg.getChildAt(1) as? TextView
            text?.setTextColor(ContextCompat.getColor(
                context, if (selected) R.color.text_primary else R.color.text_secondary))
        }
    }

    private fun updateTypeNamesRow() {
        val state = viewModel.uiState.value
        val names = state.types.joinToString("、") { it.name }
        binding.typeNamesSub.text = getString(R.string.type_names_sub_dynamic, names)
    }

    private fun requestSwitch(type: String) {
        if (type == currentType) return
        if (!isDirty()) {
            applyType(type)
            return
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.template_unsaved_title)
            .setMessage(R.string.template_unsaved_message)
            .setPositiveButton(R.string.template_unsaved_discard) { _, _ -> applyType(type) }
            .setNegativeButton(R.string.template_unsaved_keep, null)
            .show()
    }

    private fun applyType(type: String) {
        currentType = type
        viewModel.selectType(type)
        updateSegmentSelection(type)
        load(type)
    }

    private fun load(type: String) {
        if (type.isEmpty()) return
        viewLifecycleOwner.lifecycleScope.launch {
            val template = viewModel.load(type) ?: viewModel.defaultTemplate(type)
            if (_binding == null || currentType != type) return@launch
            applyTemplate(template)
        }
    }

    private fun applyTemplate(template: CardTemplate) {
        baseline = template
        binding.inputName.setText(template.name)
        binding.inputContent.setText(template.content)
        binding.inputTutorial.setText(template.tutorialUrl)
        binding.inputDisclaimer.setText(template.disclaimer)
    }

    private fun isDirty(): Boolean {
        val base = baseline ?: return false
        return binding.inputName.text.toString().trim() != base.name ||
            binding.inputContent.text.toString() != base.content ||
            binding.inputTutorial.text.toString().trim() != base.tutorialUrl ||
            binding.inputDisclaimer.text.toString().trim() != base.disclaimer
    }

    private fun save() {
        if (currentType.isEmpty()) return
        val type = currentType
        val editor = binding
        val name = binding.inputName.text.toString().trim().ifBlank { viewModel.defaultTemplate(currentType).name }
        val content = binding.inputContent.text.toString()
        val tutorial = binding.inputTutorial.text.toString().trim()
        val disclaimer = binding.inputDisclaimer.text.toString().trim()

        if (content.isBlank()) {
            showMessage(getString(R.string.template_empty_content))
            binding.inputContent.requestFocus()
            return
        }

        val typeName = viewModel.uiState.value.types.firstOrNull { it.key == type }?.name ?: type
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.template_save_confirm_title)
            .setMessage(getString(R.string.template_save_confirm_message, typeName, name))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.template_save_confirm_action) { _, _ ->
                if (_binding !== editor || currentType != type) return@setPositiveButton
                viewModel.save(type, name, content, tutorial, disclaimer)
                editor.inputName.setText(name)
                baseline = CardTemplate(
                    type = type,
                    name = name,
                    content = content,
                    tutorialUrl = tutorial,
                    disclaimer = disclaimer,
                    updatedAt = System.currentTimeMillis()
                )
            }
            .show()
    }

    private fun confirmReset() {
        if (currentType.isEmpty()) return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.template_reset_title)
            .setMessage(R.string.template_reset_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.confirm) { _, _ ->
                val default = viewModel.defaultTemplate(currentType)
                binding.inputName.setText(default.name)
                binding.inputContent.setText(default.content)
                binding.inputTutorial.setText(default.tutorialUrl)
                binding.inputDisclaimer.setText(default.disclaimer)
                showMessage(getString(R.string.template_reset_done))
            }
            .show()
    }

    private fun insertToken(token: String) {
        val target: EditText = when {
            binding.inputTutorial.hasFocus() -> binding.inputTutorial
            binding.inputDisclaimer.hasFocus() -> binding.inputDisclaimer
            else -> binding.inputContent
        }
        val editable: Editable = target.text
        val start = target.selectionStart.coerceAtLeast(0)
        val end = target.selectionEnd.coerceAtLeast(start)
        editable.replace(start, end, token)
        target.setSelection(start + token.length)
        target.requestFocus()
    }

    private fun showOverflowMenu(anchor: View) {
        PopupMenu(requireContext(), anchor).apply {
            menu.add(0, MENU_BACKUP, 0, R.string.template_backup)
            menu.add(0, MENU_ABOUT, 1, R.string.about_title)
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    MENU_BACKUP -> (activity as? MainActivity)?.showBackupDialog()
                    MENU_ABOUT -> (activity as? MainActivity)?.showAbout()
                }
                true
            }
        }.show()
    }

    private fun showMessage(message: String) {
        (activity as? MainActivity)?.showMessage(message)
    }

    private companion object {
        const val MENU_BACKUP = 1
        const val MENU_ABOUT = 2
    }
}
