package com.example.cardmanager.ui

import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan

/** Chinese editor labels carry explicit metadata; literal label-like user text stays literal. */
object TemplateTokenText {
    private data class Token(val raw: String, val label: String)
    private val tokens = mapOf(
        "{card_code}" to "【本次卡密】", "{tutorial_link}" to "【教程链接】",
        "{disclaimer}" to "【免责声明】", "{date}" to "【发货日期】"
    )
    fun display(raw: String): SpannableStringBuilder {
        val result = SpannableStringBuilder()
        val pattern = Regex("\\{(?:card_code|tutorial_link|disclaimer|date)\\}")
        var cursor = 0
        pattern.findAll(raw).forEach { match ->
            result.append(raw.substring(cursor, match.range.first))
            val start = result.length
            val label = tokens.getValue(match.value)
            result.append(label)
            result.setSpan(Token(match.value, label), start, result.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            result.setSpan(BackgroundColorSpan(0xFFCCFBF1.toInt()), start, result.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            result.setSpan(ForegroundColorSpan(0xFF0B5D57.toInt()), start, result.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            cursor = match.range.last + 1
        }
        result.append(raw.substring(cursor))
        return result
    }
    fun storage(text: CharSequence): String {
        if (text !is Spanned) return text.toString()
        val result = StringBuilder()
        var cursor = 0
        text.getSpans(0, text.length, Token::class.java).sortedBy { text.getSpanStart(it) }.forEach { token ->
            val start = text.getSpanStart(token)
            val end = text.getSpanEnd(token)
            if (start >= cursor && end > start && text.subSequence(start, end).toString() == token.label) {
                result.append(text.subSequence(cursor, start)).append(token.raw)
                cursor = end
            }
        }
        result.append(text.subSequence(cursor, text.length))
        return result.toString()
    }
}
