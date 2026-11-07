package com.example.cardmanager.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.R
import com.example.cardmanager.databinding.DialogImportBinding
import com.example.cardmanager.util.CardExpiry
import com.example.cardmanager.util.ExpiryText
import com.example.cardmanager.util.ImportParser
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class CardImportDialog : InventoryFullscreenDialog() {
    private var _binding: DialogImportBinding? = null
    private val ui get() = _binding!!
    private var expiresAt: Long? = null
    private var existing: Set<String>? = null
    private var edited = false
    private val repository get() = (requireActivity().application as CardManagerApp).repository
    /** 半屏弹层：输入框贴在手边，不再顶在状态栏下面。 */
    override val halfSheetRatio: Float = 0.62f
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View =
        DialogImportBinding.inflate(inflater, container, false).also { _binding = it }.root

    override fun onViewCreated(view: View, state: Bundle?) {
        applyBottomInsets(view)
        expiresAt = state?.getLong("expiry")?.takeIf { state.containsKey("expiry") }
        edited = state?.getBoolean("edited") ?: false
        ui.title.text = "导入 · ${requireArguments().getString("name")}"
        val file = requireArguments().getString("file")
        ui.input.isVisible = file == null
        ui.importHint.text = (if (file != null) "TXT 文件已读取。" else "") +
            "每行一张，可写：卡密----2026/12/5 13:29:05。行内时间优先；无行内时间时使用上方默认设置。"
        ui.input.isSaveEnabled = false
        ui.input.filters = arrayOf(android.text.InputFilter { source, start, end, dest, dstart, dend ->
            if (dest.length - (dend - dstart) + end - start > MAX_CHARS) {
                ui.input.error = "内容过长，请分批导入，每批最多 $MAX_CHARS 个字符；本次粘贴未加入"
                dest.subSequence(dstart, dend)
            } else null
        })
        ui.input.setText(state?.getString("raw").orEmpty())
        ui.importConfirm.isEnabled = false
        ui.importCancel.setOnClickListener { requestClose() }
        ui.expiry.setOnClickListener {
            if (!busy) ExpiryPicker.show(this, expiresAt) {
                expiresAt = it; edited = true; update()
            }
        }
        ui.input.doAfterTextChanged { edited = true; update() }
        ui.importConfirm.setOnClickListener { importCards() }
        update()
        viewLifecycleOwner.lifecycleScope.launch {
            existing = repository.allCodes().toSet()
            update()
        }
    }
    private fun raw() = requireArguments().getString("file") ?: ui.input.text.toString()
    private fun update() {
        val b = _binding ?: return
        b.importCancel.isEnabled = !busy; b.expiry.isEnabled = !busy; b.input.isEnabled = !busy
        b.expiry.text = expiresAt?.let { "默认到期：${ExpiryText.format(it)}（行内时间优先）" }
            ?: "默认到期：不设置（行内时间优先）"
        val parsed = try { ImportParser.parse(raw(), expiresAt) }
        catch (e: IllegalArgumentException) {
            b.counter.text = e.message
            b.importConfirm.text = "导入"; b.importConfirm.isEnabled = false
            return
        }
        val added = existing?.let { known -> parsed.codes.count { it !in known } } ?: 0
        val expired = parsed.entries.firstOrNull { CardExpiry.isExpired(it.expiresAt) }
        val perLine = parsed.entries.count { it.hasInlineExpiry }
        b.counter.text = when {
            expired != null -> "第 ${expired.lineNumber} 行：到期时间已过，请修改后导入"
            existing == null -> "正在读取库存…"
            else -> "共 ${parsed.totalLines} 条 · 新增 $added 条 · 重复 ${parsed.totalLines - added} 条" +
                if (perLine > 0) "\n已识别 $perLine 张卡密各自的到期时间" else ""
        }
        b.importConfirm.text = if (busy) "导入中" else "导入 $added 张"
        b.importConfirm.isEnabled = !busy && existing != null && added > 0 && expired == null
    }
    private fun importCards() {
        if (busy) return
        val value = raw()
        busy = true; update()
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val outcome = repository.importCodes(requireArguments().getString("type")!!, value, expiresAt)
                parentFragmentManager.setFragmentResult(RESULT, Bundle().apply {
                    putInt("added", outcome.added); putInt("duplicates", outcome.duplicates)
                })
                dismiss()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                busy = false; update(); _binding?.counter?.text = e.message ?: "导入失败，内容仍保留，请重试"
            }
        }
    }
    override fun requestClose() {
        if (busy) return
        if (!edited && raw().isBlank()) { dismiss(); return }
        MaterialAlertDialogBuilder(requireContext()).setTitle("取消本次导入？")
            .setMessage("尚未导入的内容与本次到期时间设置将被放弃。")
            .setNegativeButton("继续编辑", null).setPositiveButton("放弃导入") { _, _ -> dismiss() }.show()
    }
    override fun onSaveInstanceState(state: Bundle) {
        _binding?.let { state.putString("raw", it.input.text.toString()) }
        expiresAt?.let { state.putLong("expiry", it) }
        state.putBoolean("edited", edited)
        super.onSaveInstanceState(state)
    }
    override fun onDestroyView() { _binding = null; super.onDestroyView() }
    companion object {
        const val MAX_CHARS = 64_000
        const val RESULT = "inventory-import-done"
        fun newInstance(type: String, name: String, file: String?) = CardImportDialog().apply {
            require(file == null || file.length <= MAX_CHARS) { "TXT 过大，请分批导入，每批最多 $MAX_CHARS 个字符" }
            arguments = Bundle().apply { putString("type", type); putString("name", name); putString("file", file) }
        }
    }
}
