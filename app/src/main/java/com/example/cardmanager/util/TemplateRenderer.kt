package com.example.cardmanager.util

import com.example.cardmanager.data.CardTemplate

/**
 * 模板渲染。
 *
 * 支持变量：
 * - {card_code}      卡密
 * - {tutorial_link}  教程链接（为空时整行删除）
 * - {disclaimer}     免责声明（为空时整行删除；非空时单独成段，UI 用高亮块展示）
 * - {date}           生成时间 yyyy-MM-dd HH:mm
 *
 * 同一份 Rendered 同时用于复制（fullText）与预览（segments），保证所见即所发。
 */
object TemplateRenderer {

    const val TOKEN_CARD = "{card_code}"
    const val TOKEN_LINK = "{tutorial_link}"
    const val TOKEN_DISCLAIMER = "{disclaimer}"
    const val TOKEN_DATE = "{date}"

    data class Segment(val text: String, val isDisclaimer: Boolean = false)

    data class Rendered(
        val fullText: String,
        val segments: List<Segment>
    )

    fun render(template: CardTemplate, cardCode: String, now: Long = System.currentTimeMillis()): Rendered {
        var content = template.content
        val tutorial = template.tutorialUrl.trim()
        val disclaimer = template.disclaimer.trim()

        if (tutorial.isEmpty()) content = dropLinesContaining(content, TOKEN_LINK)
        if (disclaimer.isEmpty()) content = dropLinesContaining(content, TOKEN_DISCLAIMER)

        // 用一个不太可能出现在文案里的标记切出免责声明的位置
        val marker = "\u0000"
        val hasDisclaimer = content.contains(TOKEN_DISCLAIMER)
        val parts = content.replace(TOKEN_DISCLAIMER, marker).split(marker)

        fun fill(part: String): String = part
            .replace(TOKEN_CARD, cardCode)
            .replace(TOKEN_LINK, tutorial)
            .replace(TOKEN_DATE, Formatters.dateTime(now))

        val filled = parts.map(::fill)
        val fullText = if (hasDisclaimer) {
            filled.joinToString(separator = disclaimer)
        } else {
            filled.first()
        }

        val segments = mutableListOf<Segment>()
        filled.forEachIndexed { index, part ->
            val trimmed = part.trim('\n', ' ', '\t')
            if (trimmed.isNotEmpty()) segments += Segment(trimmed, false)
            if (hasDisclaimer && index < filled.lastIndex && disclaimer.isNotEmpty()) {
                segments += Segment(disclaimer, true)
            }
        }

        return Rendered(
            fullText = normalize(fullText),
            segments = if (segments.isEmpty()) listOf(Segment("")) else segments
        )
    }

    /** 将已保存的文案快照拆分还原为展示段落，避免免责声明高亮块样式跳变。 */
    fun renderSnapshot(fullText: String, disclaimer: String? = null): Rendered {
        val cleaned = normalize(fullText)
        val note = disclaimer?.trim().orEmpty()
        if (note.isNotEmpty() && cleaned.contains(note)) {
            val parts = cleaned.split(note)
            val segments = mutableListOf<Segment>()
            parts.forEachIndexed { index, part ->
                val trimmed = part.trim('\n', ' ', '\t')
                if (trimmed.isNotEmpty()) segments += Segment(trimmed, false)
                if (index < parts.lastIndex) segments += Segment(note, true)
            }
            if (segments.isNotEmpty()) return Rendered(cleaned, segments)
        }
        return Rendered(cleaned, listOf(Segment(cleaned)))
    }

    private fun dropLinesContaining(text: String, token: String): String =
        text.lineSequence()
            .filterNot { it.contains(token) }
            .joinToString("\n")

    /** 去掉首尾空白，把连续 3 个以上换行压缩成 2 个，避免删除整行后留下空洞。 */
    private fun normalize(text: String): String =
        text.replace("\r\n", "\n")
            .replace(Regex("[ \t]+\n"), "\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
}
