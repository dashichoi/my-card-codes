package com.example.cardmanager.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatEditText

/** Clipboard transfers canonical placeholders, not label text stripped of its metadata. */
class TemplateBodyInput @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : AppCompatEditText(context, attrs) {
    override fun onTextContextMenuItem(id: Int): Boolean {
        val value = text ?: return super.onTextContextMenuItem(id)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val a = minOf(selectionStart, selectionEnd).coerceAtLeast(0)
        val b = maxOf(selectionStart, selectionEnd).coerceAtLeast(a)
        return when (id) {
            android.R.id.copy, android.R.id.cut -> {
                if (a == b) return super.onTextContextMenuItem(id)
                clipboard.setPrimaryClip(ClipData.newPlainText("文案模板", TemplateTokenText.storage(value.subSequence(a, b))))
                if (id == android.R.id.cut) value.delete(a, b)
                true
            }
            android.R.id.paste, android.R.id.pasteAsPlainText -> {
                val clip = clipboard.primaryClip
                if (clip == null || clip.itemCount == 0) return true
                val insertion = TemplateTokenText.display(clip.getItemAt(0).coerceToText(context).toString())
                value.replace(a, b, insertion)
                setSelection(a + insertion.length)
                true
            }
            else -> super.onTextContextMenuItem(id)
        }
    }
}
