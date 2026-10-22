package com.example.cardmanager.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 时间显示：列表里用「今天 / 昨天 / 10月19日」，复制文案里用完整日期。 */
object Formatters {

    private val dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.CHINA)
    private val clockFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)

    fun dateTime(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMillis).atZone(zone).format(dateTimeFormatter)

    fun clock(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMillis).atZone(zone).format(clockFormatter)

    /** 「今天 14:32」「昨天 20:18」「10月19日 10:00」「2024年10月19日 10:00」 */
    fun friendlyTime(
        epochMillis: Long,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): String {
        val target = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val clock = clock(epochMillis, zone)
        return when {
            target == today -> "今天 $clock"
            target == today.minusDays(1) -> "昨天 $clock"
            target.year == today.year -> "${target.monthValue}月${target.dayOfMonth}日 $clock"
            else -> "${target.year}年${target.monthValue}月${target.dayOfMonth}日 $clock"
        }
    }

    /** 历史记录分组标题。 */
    fun dateGroup(
        epochMillis: Long,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): String {
        val target: LocalDate = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when {
            target == today -> "今天"
            target == today.minusDays(1) -> "昨天"
            target.year == today.year -> "${target.monthValue}月${target.dayOfMonth}日"
            else -> "${target.year}年${target.monthValue}月${target.dayOfMonth}日"
        }
    }

    /** 备份文件名用的时间戳：20251021-1642。 */
    fun fileStamp(now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(now).atZone(zone)
            .format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.CHINA))
}
