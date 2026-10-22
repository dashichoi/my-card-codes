package com.example.cardmanager.ui

import android.os.Bundle
import android.text.Editable
import android.view.View
import android.widget.EditText
import android.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.MainActivity
import com.example.cardmanager.R
import com.example.cardmanager.data.CardTemplate
import com.example.cardmanager.data.CardType
import com.example.cardmanager.databinding.FragmentTemplateBinding
import com.example.cardmanager.util.TemplateRenderer
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class TemplateFragment : Fragment(R.layout.fragment_template) {

    private var _binding: FragmentTemplateBinding? = null
    private val binding get() = _binding!!

    private val viewModel: TemplateViewModel by lazy {
        ViewModelProvider(this)[TemplateViewModel::class.java]
    }

    private var currentType = CardType.A
    private var baseline: CardTemplate? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentTemplateBinding.bind(view)

        currentType = viewModel.type.value
        updateSegment(currentType)
        load(currentType)

        updateTypeNamesRow()
        binding.segA.setOnClickListener { requestSwitch(CardType.A) }
        binding.segB.setOnClickListener { requestSwitch(CardType.B) }
        binding.cardTypeNames.setOnClickListener {
            (activity as? MainActivity)?.showTypeNamesDialog()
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
                viewModel.events.collect { showMessage(it) }
                launch {
                    (requireActivity().application as CardManagerApp).prefs.namesChanged.collect {
                        if (_binding != null) {
                            updateSegment(currentType)
                            updateTypeNamesRow()
                        }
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
        val normalized = CardType.from(type)
        if (normalized == currentType) return
        if (_binding == null) {
            viewModel.selectType(normalized)
            currentType = normalized
            return
        }
        requestSwitch(normalized)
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
        updateSegment(type)
        load(type)
    }

    private fun load(type: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            val template = viewModel.load(type) ?: viewModel.defaultTemplate(type)
            if (_binding == null) return@launch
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

    private fun updateSegment(type: String) {
        val selectedA = type == CardType.A
        val context = requireContext()
        binding.segAText.text = context.typeName(CardType.A)
        binding.segBText.text = context.typeName(CardType.B)
        binding.segA.setBackgroundResource(if (selectedA) R.drawable.bg_segment_selected else 0)
        binding.segB.setBackgroundResource(if (selectedA) 0 else R.drawable.bg_segment_selected)
        binding.segAText.setTextColor(
            ContextCompat.getColor(context, if (selectedA) R.color.text_primary else R.color.text_secondary)
        )
        binding.segBText.setTextColor(
            ContextCompat.getColor(context, if (selectedA) R.color.text_secondary else R.color.text_primary)
        )
    }

    private fun updateTypeNamesRow() {
        binding.typeNamesSub.text = getString(
            R.string.type_names_sub,
            requireContext().typeName(CardType.A),
            requireContext().typeName(CardType.B)
        )
    }

    private fun isDirty(): Boolean {
        val base = baseline ?: return false
        return binding.inputName.text.toString().trim() != base.name ||
            binding.inputContent.text.toString() != base.content ||
            binding.inputTutorial.text.toString().trim() != base.tutorialUrl ||
            binding.inputDisclaimer.text.toString().trim() != base.disclaimer
    }

    private fun save() {
        val name = binding.inputName.text.toString().trim()
        val content = binding.inputContent.text.toString()
        val tutorial = binding.inputTutorial.text.toString().trim()
        val disclaimer = binding.inputDisclaimer.text.toString().trim()

        if (content.isBlank()) {
            showMessage(getString(R.string.template_empty_content))
            binding.inputContent.requestFocus()
            return
        }

        viewModel.save(currentType, name, content, tutorial, disclaimer)
        baseline = CardTemplate(
            type = currentType,
            name = name.ifBlank { "${CardType.label(currentType)} 模板" },
            content = content,
            tutorialUrl = tutorial,
            disclaimer = disclaimer,
            updatedAt = System.currentTimeMillis()
        )
    }

    private fun confirmReset() {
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
