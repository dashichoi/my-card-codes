package com.example.cardmanager.util

import java.time.ZoneId

/** Plain codes or code----deadline lines, preserving first occurrence and original line numbers. */
object ImportParser {
    data class Entry(
        val code: String,
        val expiresAt: Long?,
        val lineNumber: Int,
        val hasInlineExpiry: Boolean
    )
    data class Result(val entries: List<Entry>, val totalLines: Int, val blankLines: Int) {
        val codes: List<String> get() = entries.map { it.code }
    }

    fun parse(raw: String, defaultExpiresAt: Long? = null, zone: ZoneId = ZoneId.systemDefault()): Result {
        val unique = LinkedHashMap<String, Entry>()
        var total = 0
        var blank = 0
        raw.lineSequence().forEachIndexed { index, original ->
            val line = original.trim().removePrefix("\uFEFF").trim()
            if (line.isEmpty()) { blank++; return@forEachIndexed }
            total++
            val number = index + 1
            val delimiter = line.indexOf("----")
            val code = (if (delimiter >= 0) line.substring(0, delimiter) else line).trim()
            require(code.isNotEmpty()) { "第 $number 行：卡密不能为空" }
            val inline = delimiter >= 0
            val expiry = if (!inline) defaultExpiresAt else {
                val date = line.substring(delimiter + 4).trim()
                require(date.isNotEmpty()) { "第 $number 行：缺少到期时间" }
                try { ExpiryText.parse(date, zone) }
                catch (_: IllegalArgumentException) {
                    throw IllegalArgumentException("第 $number 行：到期时间格式有误，请使用 2026/12/5 13:29:05")
                }
            }
            val previous = unique[code]
            require(previous == null || previous.expiresAt == expiry) {
                "第 $number 行：与第 ${previous?.lineNumber} 行为同一卡密，但到期时间不同，请核对"
            }
            if (previous == null) unique[code] = Entry(code, expiry, number, inline)
        }
        return Result(unique.values.toList(), total, blank)
    }
}
