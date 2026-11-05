package com.example.cardmanager.ui

import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.BackgroundColorSpan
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
import com.example.cardmanager.databinding.DialogDeliveryBinding
import com.example.cardmanager.data.DeliveryRecord
import androidx.appcompat.app.AlertDialog
import com.example.cardmanager.ui.view.TypeCardView
import com.example.cardmanager.util.Formatters
import com.example.cardmanager.util.CardExpiry
import com.example.cardmanager.util.TemplateRenderer
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import android.graphics.Typeface

class DeliverFragment : Fragment(R.layout.fragment_deliver) {

    private var _binding: FragmentDeliverBinding? = null
    private val binding get() = _binding!!
    private var shippingDialog: AlertDialog? = null
    private var shippingRecordId: Long? = null

    private val viewModel: DeliverViewModel by lazy {
        ViewModelProvider(this)[DeliverViewModel::class.java]
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentDeliverBinding.bind(view)

        binding.btnPrimary.setOnClickListener {
            val state = viewModel.uiState.value
            when {
                state.currentRecord != null -> {
                    viewModel.copyCurrent()
                    showDeliveryDetail(state.currentRecord)
                }
                state.type.isEmpty() -> (activity as? MainActivity)?.showMessage(getString(R.string.type_empty))
                state.unused <= 0 -> (activity as? MainActivity)?.openInventory(state.type)
                else -> {
                    binding.root.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    viewModel.generate()
                }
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
                launch { CardExpiry.clock().collect { renderStockNote(viewModel.uiState.value, it) } }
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
        shippingDialog?.dismiss()
        super.onDestroyView()
        _binding = null
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (hidden) shippingDialog?.dismiss()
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
        binding.subtitle.text = if (state.waiting > 0) {
            getString(R.string.deliver_queue_count, state.waiting)
        } else getString(R.string.deliver_subtitle)
        binding.queueStep.text = getString(
            if (record != null) R.string.deliver_step_sending else R.string.deliver_step_waiting
        )

        binding.previewMeta.text = when {
            record != null -> getString(R.string.deliver_preview_meta_generated, Formatters.clock(record.createdAt))
            state.nextCard != null -> getString(R.string.deliver_preview_meta_next)
            else -> getString(R.string.deliver_preview_meta_example)
        }
        binding.previewTag.text = getString(
            when {
                record != null -> R.string.deliver_tag_generated
                state.nextCard != null -> R.string.deliver_tag_next
                else -> R.string.deliver_tag_example
            }
        )
        val tagBg = if (record != null) R.color.amber_bg else R.color.brand_container
        val tagFg = if (record != null) R.color.amber_text else R.color.brand_text_muted
        binding.previewTag.backgroundTintList = ContextCompat.getColorStateList(requireContext(), tagBg)
        binding.previewTag.setTextColor(ContextCompat.getColor(requireContext(), tagFg))

        val previewCode = record?.code ?: state.nextCard?.code ?: getString(R.string.deliver_example_code)
        renderSegments(state.preview, previewCode)

        renderStockNote(state)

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
                binding.btnPrimary.setIconResource(R.drawable.ic_nav_deliver)
            }
        }
        binding.btnPrimary.isEnabled = !state.busy && state.type.isNotEmpty()
        binding.btnMarkShipped.isVisible = record != null
        binding.btnMarkShipped.isEnabled = !state.busy
        val primaryBg = if (record != null) R.color.surface_card else R.color.brand
        val primaryFg = if (record != null) R.color.text_primary else R.color.on_primary
        binding.btnPrimary.backgroundTintList = ContextCompat.getColorStateList(requireContext(), primaryBg)
        binding.btnPrimary.setTextColor(ContextCompat.getColor(requireContext(), primaryFg))
        binding.btnPrimary.iconTint = ContextCompat.getColorStateList(requireContext(), primaryFg)
        binding.btnPrimary.strokeWidth = if (record != null) density.toInt().coerceAtLeast(1) else 0
        binding.btnPrimary.strokeColor = ContextCompat.getColorStateList(requireContext(), R.color.outline)
        binding.actionNote.text = getString(
            if (record != null) R.string.deliver_note_generated else R.string.deliver_note_idle
        )

        val latest = state.latestRecord
        binding.recentCard.isVisible = latest != null && latest.id != record?.id
        if (latest != null) {
            StatusStyles.typeBadge(binding.recentBadge, latest.type)
            binding.recentCode.text = latest.code
            binding.recentTime.text = Formatters.friendlyTime(latest.createdAt)
            StatusStyles.recordStatus(binding.recentStatus, latest.status)
        }
    }

    private fun renderStockNote(state: DeliverUiState, now: Long = System.currentTimeMillis()) {
        val ui = _binding ?: return
        val pending = state.currentRecord != null
        val expiry = if (pending) null else state.nextCard?.expiresAt
        ui.previewNote.isVisible = pending || state.nextCard != null
        val summary = if (pending) getString(R.string.deliver_pending_stock, (state.waiting - 1).coerceAtLeast(0))
            else getString(R.string.deliver_next_stock, state.waiting)
        ui.previewNote.text = if (expiry == null) summary else "$summary · ${CardExpiry.label(expiry, now)}"
        ui.previewNote.setTextColor(ContextCompat.getColor(requireContext(),
            if (CardExpiry.isSoon(expiry, now) || CardExpiry.isExpired(expiry, now)) R.color.amber_text else R.color.text_secondary))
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
        val builder = SpannableStringBuilder(text)

        if (code.isNotBlank()) {
            var index = text.indexOf(code)
            while (index >= 0) {
                // Character spans allow long keys to wrap; a ReplacementSpan clips the whole key.
                builder.setSpan(BackgroundColorSpan(ContextCompat.getColor(context, R.color.brand_container)),
                    index, index + code.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                builder.setSpan(ForegroundColorSpan(ContextCompat.getColor(context, R.color.brand_deep)),
                    index, index + code.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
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
                requireContext().copyToClipboard("卡密", event.record.content)
                activity.showMessage(getString(R.string.deliver_copied, event.remaining))
                showDeliveryDetail(event.record)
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
            is DeliverEvent.Shipped -> {
                if (shippingRecordId == event.recordId) shippingDialog?.dismiss()
                activity.showMessage(getString(R.string.deliver_marked_shipped))
            }
        }
    }

    private fun showDeliveryDetail(record: DeliveryRecord) {
        if (_binding == null || shippingDialog != null) return
        val db = DialogDeliveryBinding.inflate(layoutInflater)
        val dialog = MaterialAlertDialogBuilder(requireContext()).setView(db.root).create()
        db.code.text = record.code
        db.createdAt.setText(R.string.deliver_detail_hint)
        db.content.text = record.content
        db.btnCopy.setOnClickListener {
            requireContext().copyToClipboard("卡密", record.content)
            dialog.dismiss()
        }
        db.btnMarkShipped.setOnClickListener { confirmMarkShipped(record) }
        shippingDialog = dialog
        shippingRecordId = record.id
        dialog.setOnDismissListener { shippingDialog = null; shippingRecordId = null }
        dialog.show()
    }

    private fun confirmMarkShipped(record: DeliveryRecord? = viewModel.uiState.value.currentRecord) {
        record ?: return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.deliver_confirm_ship_title)
            .setMessage(getString(R.string.deliver_confirm_ship_message, record.code))
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.deliver_confirm_ship_action) { _, _ ->
                viewModel.markCurrentShipped(record.id)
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
