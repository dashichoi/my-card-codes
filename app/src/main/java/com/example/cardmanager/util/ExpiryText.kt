package com.example.cardmanager.util

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

object ExpiryText {
    private val parser = DateTimeFormatter.ofPattern("uuuu/M/d H:mm[:ss]").withResolverStyle(ResolverStyle.STRICT)
    private val display = DateTimeFormatter.ofPattern("uuuu/M/d HH:mm:ss")
    fun parse(value: String, zone: ZoneId = ZoneId.systemDefault()): Long {
        val text = value.trim().replace(Regex("^到期\\s*[:：]?\\s*"), "")
            .replace('-', '/').replace(Regex("\\s+"), " ")
        try {
            val local = LocalDateTime.parse(text, parser)
            val zoned = local.atZone(zone)
            require(zoned.toLocalDateTime() == local) { "当前时区不存在这个时间" }
            return zoned.toInstant().toEpochMilli()
        } catch (e: java.time.DateTimeException) {
            throw IllegalArgumentException("时间格式有误，请输入：到期 2026/12/5 13:29:05", e)
        }
    }
    fun format(value: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        display.format(Instant.ofEpochMilli(value).atZone(zone))
}
