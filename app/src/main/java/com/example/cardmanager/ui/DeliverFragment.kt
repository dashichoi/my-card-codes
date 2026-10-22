package com.example.cardmanager.ui

import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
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
import com.example.cardmanager.databinding.FragmentDeliverBinding
import com.example.cardmanager.ui.view.PillSpan
import com.example.cardmanager.ui.view.TypeCardView
import com.example.cardmanager.util.Formatters
import com.example.cardmanager.util.TemplateRenderer
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import android.graphics.Typeface

class DeliverFragment : Fragment(R.layout.fragment_deliver) {

    private var _binding: FragmentDeliverBinding? = null
    private val binding get() = _binding!!

    private val viewModel: DeliverViewModel by lazy {
        ViewModelProvider(this)[DeliverViewModel::class.java]
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentDeliverBinding.bind(view)

        binding.btnPrimary.setOnClickListener {
            val state = viewModel.uiState.value
            when {
                state.currentRecord != null -> viewModel.copyCurrent()
                state.type.isEmpty() -> (activity as? MainActivity)?.showMessage(getString(R.string.type_empty))
                state.unused <= 0 -> (activity as? MainActivity)?.openInventory(state.type)
                else -> confirmGenerate()
            }
        }
        binding.btnMarkShipped.setOnClickListener { confirmMarkShipped() }
        binding.recentCard.setOnClickListener { viewModel.copyLatest() }
        binding.btnEditTemplate.setOnClickListener {
            (activity as? MainActivity)?.openTemplate(viewModel.uiState.value.type)
        }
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
        _binding = null
    }

    private fun render(state: DeliverUiState) {
        // 类型卡横向滚动，数量动态
        val row = binding.typeCardRow
        row.removeAllViews()
        val density = resources.displayMetrics.density
        state.types.forEachIndexed { index, stat ->
            val card = TypeCardView(requireContext())
            val width = if (state.types.size <= 2) 0 else (148 * density).toInt()
            val params = LinearLayout.LayoutParams(
                if (width == 0) 0 else width,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (width == 0) weight = 1f
                if (index > 0) marginStart = (12 * density).toInt()
            }
            card.layoutParams = params
            card.bind(stat.key, stat.name, stat.unused, stat.generated, stat.shipped, stat.key == state.type)
            card.setOnClickListener { viewModel.selectType(stat.key) }
            row.addView(card)
        }

        val currentName = state.currentTypeName
        binding.sectionLabel.text = getString(R.string.deliver_section, currentName)

        val record = state.currentRecord
        binding.subtitle.text = getString(
            if (record != null) R.string.deliver_subtitle_generated else R.string.deliver_subtitle
        )

        binding.previewMeta.text = if (record != null) {
            getString(R.string.deliver_preview_meta_generated, Formatters.clock(record.createdAt))
        } else {
            getString(R.string.deliver_preview_meta_example)
        }
        binding.previewTag.text = getString(
            if (record != null) R.string.deliver_tag_generated else R.string.deliver_tag_example
        )
        val tagBg = if (record != null) R.color.amber_bg else R.color.brand_container
        val tagFg = if (record != null) R.color.amber_text else R.color.brand_text_muted
        binding.previewTag.backgroundTintList = ContextCompat.getColorStateList(requireContext(), tagBg)
        binding.previewTag.setTextColor(ContextCompat.getColor(requireContext(), tagFg))

        val previewCode = record?.code ?: getString(R.string.deliver_example_code)
        renderSegments(state.preview, previewCode)

        binding.previewNote.isVisible = record != null
        if (record != null) {
            binding.previewNote.text =
                getString(R.string.deliver_stock_change, state.unused + 1, state.unused)
        }

        when {
            record != null -> {
                binding.btnPrimary.text = getString(R.string.deliver_copy_again)
                binding.btnPrimary.setIconResource(R.drawable.ic_copy)
            }
            state.unused <= 0 -> {
                binding.btnPrimary.text = getString(R.string.deliver_generate_empty, currentName)
                binding.btnPrimary.setIconResource(R.drawable.ic_plus)
            }
            else -> {
                binding.btnPrimary.text = getString(R.string.deliver_generate)
                binding.btnPrimary.setIconResource(R.drawable.ic_copy)
            }
        }
        binding.btnPrimary.isEnabled = !state.busy && state.type.isNotEmpty()
        binding.btnMarkShipped.isVisible = record != null
        binding.btnMarkShipped.isEnabled = !state.busy
        binding.actionNote.text = getString(
            if (record != null) R.string.deliver_note_generated else R.string.deliver_note_idle
        )

        val latest = state.latestRecord
        binding.recentCard.isVisible = latest != null
        if (latest != null) {
            StatusStyles.typeBadge(binding.recentBadge, latest.type)
            binding.recentCode.text = latest.code
            binding.recentTime.text = Formatters.friendlyTime(latest.createdAt)
            StatusStyles.recordStatus(binding.recentStatus, latest.status)
        }
    }

    private fun renderSegments(rendered: TemplateRenderer.Rendered?, code: String) {
        val container = binding.previewSegments
        container.removeAllViews()
        val context = requireContext()
        val density = resources.displayMetrics.density
        val segments = rendered?.segments ?: listOf(TemplateRenderer.Segment("模板缺失"))

        segments.forEachIndexed { index, segment ->
            val textView = TextView(context)
            if (segment.isDisclaimer) {
                textView.background = ContextCompat.getDrawable(context, R.drawable.bg_disclaimer)
                textView.setTextColor(ContextCompat.getColor(context, R.color.amber_text))
                textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                textView.typeface = Typeface.DEFAULT
                textView.setPadding(
                    (10 * density).toInt(), (8 * density).toInt(),
                    (10 * density).toInt(), (8 * density).toInt()
                )
                textView.text = segment.text
            } else {
                textView.setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                textView.typeface = Typeface.MONOSPACE
                textView.text = highlight(segment.text, code)
            }
            textView.setLineSpacing(0f, if (segment.isDisclaimer) 1.5f else 1.7f)
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = if (index == 0) 0 else (10 * density).toInt() }
            container.addView(textView, params)
        }
    }

    private fun highlight(text: String, code: String): CharSequence {
        val context = requireContext()
        val density = resources.displayMetrics.density
        val builder = SpannableStringBuilder(text)

        if (code.isNotBlank()) {
            val pill = PillSpan(
                ContextCompat.getColor(context, R.color.brand_container),
                ContextCompat.getColor(context, R.color.brand_deep),
                3f * density, 1.5f * density, 5f * density
            )
            var index = text.indexOf(code)
            while (index >= 0) {
                builder.setSpan(pill, index, index + code.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                index = text.indexOf(code, index + code.length)
            }
        }

        Regex("https?://\\S+").findAll(text).forEach { match ->
            builder.setSpan(
                ForegroundColorSpan(ContextCompat.getColor(context, R.color.brand)),
                match.range.first, match.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        return builder
    }

    private fun handleEvent(event: DeliverEvent) {
        val activity = activity as? MainActivity ?: return
        when (event) {
            is DeliverEvent.Generated -> {
                requireContext().copyToClipboard("卡密", event.content)
                activity.showMessage(getString(R.string.deliver_copied, event.remaining))
            }
            is DeliverEvent.Copied -> {
                requireContext().copyToClipboard("卡密", event.content)
                activity.showMessage(getString(R.string.deliver_copied_again))
            }
            is DeliverEvent.NoStock -> {
                val name = viewModel.uiState.value.types.firstOrNull { it.key == event.type }?.name ?: event.type
                activity.showMessage(getString(R.string.deliver_no_stock, name))
                activity.openInventory(event.type)
            }
            is DeliverEvent.Message -> activity.showMessage(event.text)
        }
    }

    private fun confirmGenerate() {
        val state = viewModel.uiState.value
        if (state.busy) return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.deliver_confirm_generate_title)
            .setMessage(getString(R.string.deliver_confirm_generate_message, state.currentTypeName, state.unused))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.deliver_confirm_generate_action) { _, _ ->
                binding.root.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                viewModel.generate()
            }
            .show()
    }

    private fun confirmMarkShipped() {
        if (viewModel.uiState.value.currentRecord == null) return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.deliver_confirm_ship_title)
            .setMessage(R.string.deliver_confirm_ship_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.deliver_confirm_ship_action) { _, _ ->
                viewModel.markCurrentShipped()
            }
            .show()
    }

    private fun showOverflowMenu(anchor: View) {
        PopupMenu(requireContext(), anchor).apply {
            menu.add(0, MENU_TYPE_NAMES, 0, R.string.type_names)
            menu.add(0, MENU_BACKUP, 1, R.string.template_backup)
            menu.add(0, MENU_ABOUT, 2, R.string.about_title)
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    MENU_TYPE_NAMES -> (activity as? MainActivity)?.showTypeManagerDialog()
                    MENU_BACKUP -> (activity as? MainActivity)?.showBackupDialog()
                    MENU_ABOUT -> (activity as? MainActivity)?.showAbout()
                }
                true
            }
        }.show()
    }

    private companion object {
        const val MENU_TYPE_NAMES = 1
        const val MENU_BACKUP = 2
        const val MENU_ABOUT = 3
    }
}
