package com.example.cardmanager.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.app.Dialog
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.EditText
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import coil.load
import com.example.cardmanager.MainActivity
import com.example.cardmanager.R
import com.example.cardmanager.databinding.DialogImagePreviewBinding
import com.example.cardmanager.util.ImageOcr
import com.example.cardmanager.util.ImageStore
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class QuickImageActions(
    private val fragment: Fragment,
    private val store: ImageStore,
    private val onText: (String) -> Unit
) {
    private var job: Job? = null
    private val dialogs = mutableListOf<Dialog>()
    private fun message(text: String) { (fragment.activity as? MainActivity)?.showMessage(text) }

    fun copy(name: String) {
        try {
            check(store.file(name).exists()) { "图片文件已丢失" }
            val context = fragment.requireContext()
            context.getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newUri(context.contentResolver, "快捷图片", store.uri(name)))
            message(context.getString(R.string.quick_image_copied))
        } catch (e: Exception) { message(e.message ?: "复制图片失败") }
    }

    fun preview(name: String) {
        val context = fragment.requireContext()
        val dialog = Dialog(context, R.style.Theme_CardManager_ImagePreview)
        val binding = DialogImagePreviewBinding.inflate(LayoutInflater.from(dialog.context))
        dialog.setContentView(binding.root)
        binding.imagePreview.load(store.file(name)) { size(2400, 2400) }
        binding.btnClose.setOnClickListener { dialog.dismiss() }
        binding.btnCopyImage.setOnClickListener { copy(name); dialog.dismiss() }
        binding.btnRecognize.setOnClickListener {
            recognize(name)
            dialog.dismiss()
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        dialogs += dialog
        store.pin(listOf(name))
        dialog.setOnDismissListener { store.unpin(listOf(name)); dialogs.remove(dialog) }
        dialog.show()
        dialog.window?.let { window ->
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            WindowCompat.setDecorFitsSystemWindows(window, false)
            WindowCompat.getInsetsController(window, binding.root).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
            ViewCompat.requestApplyInsets(binding.root)
        }
    }

    fun recognize(name: String) {
        if (job?.isCompleted == false) return
        val context = fragment.requireContext()
        val progress = MaterialAlertDialogBuilder(context).setMessage(R.string.quick_image_recognizing)
            .setNegativeButton(R.string.cancel) { _, _ -> job?.cancel() }.create()
        progress.setOnCancelListener { job?.cancel() }
        dialogs += progress
        store.pin(listOf(name))
        progress.show()
        job = fragment.viewLifecycleOwner.lifecycleScope.launch {
            try {
                val text = ImageOcr.recognize(store.file(name))
                if (text.isBlank()) message(context.getString(R.string.quick_image_no_text))
                else {
                    val editor = EditText(context).apply {
                        setText(text)
                        inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        minLines = 5; maxLines = 12
                        textSize = 15f
                        setPadding(24, 12, 24, 12)
                    }
                    val result = MaterialAlertDialogBuilder(context)
                        .setTitle(R.string.quick_image_result).setView(editor)
                        .setMessage(R.string.quick_image_result_hint)
                        .setNegativeButton(R.string.close, null)
                        .setPositiveButton(R.string.quick_image_copy_text) { _, _ ->
                            context.copyToClipboard("识别文字", editor.text.toString())
                            message(context.getString(R.string.copied))
                        }
                        .setNeutralButton(R.string.quick_image_save_text) { _, _ -> onText(editor.text.toString()) }
                        .create()
                    dialogs += result
                    result.show()
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { message(context.getString(R.string.quick_image_ocr_failed)) }
            finally { progress.dismiss(); store.unpin(listOf(name)) }
        }
    }

    fun close() { job?.cancel(); dialogs.toList().forEach { it.dismiss() }; dialogs.clear() }
}
