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
import androidx.core.view.children
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.MainActivity
import com.example.cardmanager.R
import com.example.cardmanager.databinding.FragmentDeliverBinding
import com.example.cardmanager.databinding.DialogDeliveryBinding
import com.example.cardmanager.data.DeliveryRecord
import androidx.appcompat.app.AlertDialog
import com.example.cardmanager.ui.view.TypeCardView
import com.example.cardmanager.util.Formatters
import com.example.cardmanager.util.CardExpiry
import com.example.cardmanager.util.ExpiryText
import com.example.cardmanager.util.TemplateRenderer
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import android.graphics.Typeface

class DeliverFragment : Fragment(R.layout.fragment_deliver) {

    private var _binding: FragmentDeliverBinding? = null
    private val binding get() = _binding!!
    private var shippingDialog: AlertDialog? = null
    private var shippingRecordId: Long? = null
    private var pendingCard: Pair<String, Long>? = null

    private val viewModel: DeliverViewModel by lazy {
        ViewModelProvider(this)[DeliverViewModel::class.java]
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        _binding = FragmentDeliverBinding.bind(view)
        (binding.previewTag.parent as ViewGroup).also { parent ->
            parent.removeView(binding.previewTag)
            parent.isVisible = false
        }
        (binding.ticketType.parent as ViewGroup).removeView(binding.ticketType)
        binding.ticketMetaRow.addView(binding.previewTag)
        binding.ticketMetaRow.addView(binding.ticketType, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        binding.ticketType.gravity = android.view.Gravity.END
        childFragmentManager.setFragmentResultListener(TypePickerDialog.RESULT, viewLifecycleOwner) { _, result ->
            val selected = result.getString("type") ?: return@setFragmentResultListener
            if (selected != viewModel.uiState.value.type) viewModel.selectType(selected)
        }
        binding.typePicker.setOnClickListener {
            if (childFragmentManager.findFragmentByTag("type-picker") == null) {
                TypePickerDialog.newInstance(viewModel.uiState.value.type).show(childFragmentManager, "type-picker")
            }
        }
        val restored = savedInstanceState
        if (pendingCard == null && restored?.containsKey("pendingCard") == true) {
            pendingCard = restored.getString("pendingType")?.let { it to restored.getLong("pendingCard") }
        }
        pendingCard?.let { viewModel.selectCard(it.first, it.second) }
        pendingCard = null
        childFragmentManager.setFragmentResultListener(CardChoiceDialog.RESULT, viewLifecycleOwner) { _, result ->
            val type = result.getString("type") ?: return@setFragmentResultListener
            if (type == viewModel.uiState.value.type && viewModel.uiState.value.currentRecord == null) {
                viewModel.selectCard(type, result.getLong("card").takeIf { result.containsKey("card") })
            }
        }
        binding.btnChooseCard.setOnClickListener { showCardChoice() }

        binding.btnPrimary.setOnClickListener {
            val state = viewModel.uiState.value
            when {
                state.selectionConflict -> showSelectionConflict(state)
                state.currentRecord != null -> {
                    viewModel.copyCurrent()
                    showDeliveryDetail(state.currentRecord)
                }
                state.selectionUnavailable -> showCardChoice()
                state.type.isEmpty() -> (activity as? MainActivity)?.showMessage(getString(R.string.type_empty))
                state.unused <= 0 -> (activity as? MainActivity)?.openInventory(state.type)
                else -> {
                    binding.root.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    confirmGenerate(state)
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
                launch { bindStats() }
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

    fun selectCard(type: String, id: Long) {
        if (_binding == null) pendingCard = type to id else viewModel.selectCard(type, id)
    }

    override fun onSaveInstanceState(state: Bundle) {
        pendingCard?.let { state.putString("pendingType", it.first); state.putLong("pendingCard", it.second) }
        super.onSaveInstanceState(state)
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (hidden) shippingDialog?.dismiss()
        else if (_binding != null) {
            viewModel.selectType((requireActivity().application as CardManagerApp).prefs.selectedType)
        }
    }

    private fun render(state: DeliverUiState) {
        val density = resources.displayMetrics.density
        binding.typePicker.bind(state.currentTypeName, state.unused)
        binding.typePicker.isEnabled = !state.busy

        val currentName = state.currentTypeName
        binding.sectionLabel.text = "本次发货"

        val record = state.currentRecord
        binding.btnChooseCard.text = if (state.selectionConflict) "处理冲突" else if (state.manualSelection && record == null) "更换卡密" else "指定卡密"
        binding.btnChooseCard.isEnabled = !state.busy && (record == null || state.selectionConflict) && state.type.isNotEmpty()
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
        if (state.selectionConflict) {
            binding.previewMeta.text = "本次指定未执行，请先处理待确认发货的卡密"
            binding.previewTag.text = "选卡冲突"
        } else if (state.selectionUnavailable) {
            binding.previewMeta.text = "所选卡密已失效，请重新选择"
            binding.previewTag.text = "重新选择"
        } else if (state.manualSelection && record == null) {
            binding.previewMeta.text = "已手动指定本次发货卡密"
            binding.previewTag.text = "手动选择"
        }
        val tagBg = if (record != null) R.color.amber_bg else R.color.brand_container
        val tagFg = if (record != null) R.color.amber_text else R.color.brand_text_muted
        binding.previewTag.backgroundTintList = ContextCompat.getColorStateList(requireContext(), tagBg)
        binding.previewTag.setTextColor(ContextCompat.getColor(requireContext(), tagFg))

        val previewCode = record?.code ?: state.nextCard?.code ?: getString(R.string.deliver_example_code)
        binding.ticketCode.text = if (state.selectionConflict || state.selectionUnavailable) "请重新选择卡密" else record?.code ?: state.nextCard?.code ?: "当前暂无可用卡密"
        binding.ticketType.text = state.currentTypeName
        renderSegments(state.preview, previewCode)

        renderStockNote(state)

        when {
            state.selectionConflict -> {
                binding.btnPrimary.text = "处理待确认发货的卡密"
                binding.btnPrimary.setIconResource(R.drawable.ic_copy)
            }
            record != null -> {
                binding.btnPrimary.text = getString(R.string.deliver_copy_again)
                binding.btnPrimary.setIconResource(R.drawable.ic_copy)
            }
            state.selectionUnavailable -> {
                binding.btnPrimary.text = "重新选择卡密"
                binding.btnPrimary.setIconResource(R.drawable.ic_plus)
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

    private fun showCardChoice() {
        val state = viewModel.uiState.value
        if (state.selectionConflict) { showSelectionConflict(state); return }
        if (state.currentRecord != null) {
            (activity as? MainActivity)?.showMessage("请先处理当前待确认发货的卡密")
            return
        }
        if (state.type.isBlank() || state.busy || childFragmentManager.findFragmentByTag("card-choice") != null) return
        CardChoiceDialog.newInstance(state.type, state.currentTypeName,
            state.nextCard?.id.takeIf { state.manualSelection }).show(childFragmentManager, "card-choice")
    }

    private fun showSelectionConflict(state: DeliverUiState) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("本次指定卡密未执行")
            .setMessage("当前类型已有另一张卡密待确认发货：${state.currentRecord?.code ?: "请检查库存"}。\n不会复制或自动切换到你刚指定的卡密，请先处理现有发货。")
            .setNegativeButton("取消本次指定") { _, _ -> viewModel.selectCard(state.type, null) }
            .setPositiveButton("查看待确认发货") { _, _ ->
                viewModel.selectCard(state.type, null)
                state.currentRecord?.let { showDeliveryDetail(it) }
            }
            .setOnCancelListener { viewModel.selectCard(state.type, null) }
            .show()
    }

    private fun confirmGenerate(state: DeliverUiState) {
        val card = state.nextCard ?: return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("确认使用这张卡密发货？")
            .setMessage("类型：${state.currentTypeName}\n卡密：${card.code}\n到期：${card.expiresAt?.let { ExpiryText.format(it) } ?: "不设期限"}\n确认后取出并复制，该卡密将进入待确认发货。")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认发货") { _, _ -> viewModel.generate(state.type, card.id) }.show()
    }

    private fun renderStockNote(state: DeliverUiState, now: Long = System.currentTimeMillis()) {
        val ui = _binding ?: return
        val pending = state.currentRecord != null
        val expiry = if (pending) state.reservedCard?.expiresAt else state.nextCard?.expiresAt
        ui.ticketExpiry.text = when {
            state.selectionConflict || state.selectionUnavailable -> "指定未执行，不会自动换卡"
            pending && state.reservedCard == null -> "原卡密已不存在 · 保留当时发货记录"
            !pending && state.nextCard == null -> "请先到库存导入可用卡密"
            expiry != null -> "到期 ${ExpiryText.format(expiry)}" + if (pending || state.manualSelection) "" else " · 先到期先取出"
            else -> "不设期限"
        }
        ui.ticketExpiry.setTextColor(ContextCompat.getColor(requireContext(),
            if (CardExpiry.isSoon(expiry, now) || CardExpiry.isExpired(expiry, now)) R.color.amber_text else R.color.text_secondary))
        ui.previewNote.isVisible = false
        ui.previewSafetyNote.text = if (pending) "已取出的卡密不会更换，复制不会再次扣库存。" else "选卡不扣库存，确认取出才会预留这一张。"
        ui.previewTag.text = when {
            state.selectionConflict -> "选卡冲突"
            state.selectionUnavailable -> "重新选择"
            pending -> "待确认发货"
            CardExpiry.isExpired(expiry, now) -> "已过期"
            CardExpiry.isSoon(expiry, now) -> "24 小时内到期"
            state.manualSelection -> "手动指定"
            state.nextCard != null -> "自动选择"
            else -> "暂无库存"
        }
        val warn = pending || CardExpiry.isSoon(expiry, now) || CardExpiry.isExpired(expiry, now)
        ui.previewTag.backgroundTintList = ContextCompat.getColorStateList(requireContext(), if (warn) R.color.amber_bg else R.color.brand_container)
        ui.previewTag.setTextColor(ContextCompat.getColor(requireContext(), if (warn) R.color.amber_text else R.color.brand))
        val summary = if (pending) getString(R.string.deliver_pending_stock, (state.waiting - 1).coerceAtLeast(0))
            else getString(R.string.deliver_next_stock, state.waiting)
        ui.previewNote.text = if (pending) "$summary · 已取出任务不会换卡" else "$summary · 自动按先到期先出，未设期限最后"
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
                textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                textView.typeface = Typeface.DEFAULT
                textView.setPadding(
                    (10 * density).toInt(), (8 * density).toInt(),
                    (10 * density).toInt(), (8 * density).toInt()
                )
                textView.text = segment.text
            } else {
                textView.setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                textView.typeface = Typeface.DEFAULT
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

    /** 工作台顶部统计：在库 / 待确认 / 累计发货。 */
    private suspend fun bindStats() {
        val repository = (requireActivity().application as CardManagerApp).repository
        combine(
            repository.observeCounts(),
            repository.observeRecordCount()
        ) { counts, records ->
            counts.filter { it.status == CardStatus.UNUSED }.sumOf { it.count } to
                (counts.filter { it.status == CardStatus.GENERATED }.sumOf { it.count } to records)
        }.collect { (stock, pendingTotal) ->
            if (_binding == null) return@collect
            binding.statStockValue.text = stock.toString()
            binding.statPendingValue.text = pendingTotal.first.toString()
            binding.statShippedValue.text = pendingTotal.second.toString()
        }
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
            menu.add(0, MENU_APPEARANCE, 2, R.string.appearance_title)
            menu.add(0, MENU_ABOUT, 3, R.string.about_title)
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    MENU_TYPE_NAMES -> (activity as? MainActivity)?.showTypeManagerDialog()
                    MENU_BACKUP -> (activity as? MainActivity)?.showBackupDialog()
                    MENU_APPEARANCE -> (activity as? MainActivity)?.showAppearanceDialog()
                    MENU_ABOUT -> (activity as? MainActivity)?.showAbout()
                }
                true
            }
        }.show()
    }

    private companion object {
        const val MENU_TYPE_NAMES = 1
        const val MENU_BACKUP = 2
        const val MENU_APPEARANCE = 4
        const val MENU_ABOUT = 3
    }
}
