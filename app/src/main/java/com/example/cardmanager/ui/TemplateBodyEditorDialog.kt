package com.example.cardmanager.ui

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.TextView
import android.widget.ArrayAdapter
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.DialogFragment
import com.example.cardmanager.R
import com.example.cardmanager.util.TemplateRenderer
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Editing never writes the repository. Only explicit completion returns a page draft. */
class TemplateBodyEditorDialog : DialogFragment() {
    private var input: EditText? = null
    private var initial = ""
    private var discardDialog: androidx.appcompat.app.AlertDialog? = null
    private var picker: androidx.appcompat.app.AlertDialog? = null

    override fun getTheme() = R.style.Theme_CardManager_Editor

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog = ComponentDialog(requireContext(), theme).apply {
        setCanceledOnTouchOutside(false)
        onBackPressedDispatcher.addCallback(this@TemplateBodyEditorDialog, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { requestClose() }
        })
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.dialog_template_body_editor, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        initial = requireArguments().getString("content").orEmpty()
        val editor = view.findViewById<EditText>(R.id.bodyEditorInput)
        input = editor
        editor.setText(TemplateTokenText.display(savedInstanceState?.getString("draft") ?: initial))
        val start = (savedInstanceState?.getInt("cursorStart") ?: editor.length()).coerceIn(0, editor.length())
        val end = (savedInstanceState?.getInt("cursorEnd") ?: start).coerceIn(start, editor.length())
        editor.setSelection(start, end)
        view.findViewById<View>(R.id.bodyEditorCancel).setOnClickListener { requestClose() }
        view.findViewById<View>(R.id.bodyEditorDone).setOnClickListener {
            if (editor.text.isBlank()) { editor.error = "文案不能为空"; return@setOnClickListener }
            val stored = TemplateTokenText.storage(editor.text)
            if (!stored.contains(TemplateRenderer.TOKEN_CARD)) {
                editor.error = "请保留【本次卡密】标签，可通过「插入自动内容」添加"
                return@setOnClickListener
            }
            parentFragmentManager.setFragmentResult(RESULT, Bundle().apply {
                putString("content", stored)
                putString("scope", requireArguments().getString("scope"))
            })
            dismiss()
        }
        view.findViewById<View>(R.id.bodyEditorInsert).setOnClickListener { showPicker() }
        ViewCompat.setOnApplyWindowInsetsListener(view) { root, insets ->
            val system = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime())
            root.setPadding(system.left, system.top, system.right, maxOf(system.bottom, keyboard.bottom))
            insets
        }
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.let {
            WindowCompat.setDecorFitsSystemWindows(it, false)
            it.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            it.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        view?.let { ViewCompat.requestApplyInsets(it) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        input?.let {
            outState.putString("draft", TemplateTokenText.storage(it.text))
            outState.putInt("cursorStart", it.selectionStart)
            outState.putInt("cursorEnd", it.selectionEnd)
        }
        super.onSaveInstanceState(outState)
    }

    private fun showPicker() {
        val editor = input ?: return
        // Keep the insertion range even when the explanatory picker takes focus.
        val start = editor.selectionStart.coerceAtLeast(0)
        val end = editor.selectionEnd.coerceAtLeast(start)
        val adapter = object : ArrayAdapter<Option>(requireContext(), android.R.layout.simple_list_item_2, android.R.id.text1, OPTIONS) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = super.getView(position, convertView, parent)
                row.findViewById<TextView>(android.R.id.text1).apply {
                    text = OPTIONS[position].title; textSize = 16f
                    setTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.text_primary))
                }
                row.findViewById<TextView>(android.R.id.text2).apply {
                    text = OPTIONS[position].description; textSize = 13f
                    isSingleLine = false
                    setTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.text_secondary))
                }
                row.minimumHeight = (80 * resources.displayMetrics.density).toInt()
                return row
            }
        }
        picker = MaterialAlertDialogBuilder(requireContext()).setTitle("选择要自动填入的内容")
            .setAdapter(adapter) { _, index ->
                val option = OPTIONS[index]
                val label = TemplateTokenText.display(option.token)
                editor.text.replace(start, end, label)
                editor.setSelection(start + label.length)
                editor.requestFocus()
                view?.findViewById<TextView>(R.id.bodyEditorHelp)?.text = "已插入${option.title}，发货时自动替换为实际内容。"
            }.setNegativeButton("取消", null).show()
    }

    private fun requestClose() {
        if (input?.text?.let { TemplateTokenText.storage(it) } == initial) { dismiss(); return }
        if (discardDialog?.isShowing == true) return
        discardDialog = MaterialAlertDialogBuilder(requireContext()).setTitle("放弃这次文案编辑？")
            .setMessage("本次编辑尚未完成，返回后仍保留进入编辑前的文案。")
            .setNegativeButton("继续编辑", null).setPositiveButton("放弃修改") { _, _ -> dismiss() }.show()
    }

    override fun onDestroyView() {
        picker?.dismiss(); discardDialog?.dismiss(); input = null
        super.onDestroyView()
    }

    data class Option(val title: String, val description: String, val token: String)

    companion object {
        const val RESULT = "template-body-editor-done"
        val OPTIONS = listOf(
            Option("本次卡密", "发货时填入取出的卡密，无需手动输入", TemplateRenderer.TOKEN_CARD),
            Option("教程链接", "使用模板页的教程链接；未设置时省略所在行", TemplateRenderer.TOKEN_LINK),
            Option("免责声明", "使用模板页的免责声明；未设置时省略所在行", TemplateRenderer.TOKEN_DISCLAIMER),
            Option("发货日期", "填入生成文案时的日期和时间", TemplateRenderer.TOKEN_DATE)
        )
        fun newInstance(content: String, scope: String) = TemplateBodyEditorDialog().apply {
            arguments = Bundle().apply { putString("content", content); putString("scope", scope) }
        }
    }
}
