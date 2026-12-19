package com.example.cardmanager.util

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow

object CardExpiry {
    private const val MINUTE = 60_000L
    private const val DAY = 24 * 60 * MINUTE

    fun isExpired(expiresAt: Long?, now: Long = System.currentTimeMillis()) =
        expiresAt != null && expiresAt <= now

    fun isSoon(expiresAt: Long?, now: Long = System.currentTimeMillis()) =
        expiresAt != null && expiresAt > now && expiresAt - now <= DAY

    fun label(expiresAt: Long?, now: Long = System.currentTimeMillis()): String {
        if (expiresAt == null) return "不设有效期"
        if (isExpired(expiresAt, now)) return "已过期"
        val minutes = (expiresAt - now) / MINUTE
        val duration = when {
            minutes < 1 -> "不足 1 分钟"
            minutes < 60 -> "剩余 ${minutes} 分钟"
            minutes < 1440 -> "剩余 ${minutes / 60} 小时 ${minutes % 60} 分钟"
            else -> "剩余 ${minutes / 1440} 天 ${(minutes % 1440) / 60} 小时"
        }
        return if (isSoon(expiresAt, now)) "即将到期 · $duration" else duration
    }

    fun clock(intervalMs: Long = 15_000L) = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(intervalMs)
        }
    }

    /**
     * 按当前数据里最近的有效期/24小时临期切换点智能休眠，避免无临期卡密时每秒空转。
     * 同时也保证存在即将在几秒内过期的卡密时能在精确边界触发刷新。
     */
    fun nextTickDelayMs(deadlines: Iterable<Long?>, now: Long = System.currentTimeMillis()): Long? {
        var nextBoundary = Long.MAX_VALUE
        for (expiresAt in deadlines) {
            if (expiresAt == null || expiresAt <= now) continue
            if (expiresAt < nextBoundary) nextBoundary = expiresAt
            val soonThreshold = expiresAt - DAY
            if (soonThreshold > now && soonThreshold < nextBoundary) {
                nextBoundary = soonThreshold
            }
        }
        if (nextBoundary == Long.MAX_VALUE) return null
        return (nextBoundary - now).coerceAtLeast(200L).coerceAtMost(60_000L)
    }

    fun watchDeadlines(deadlines: Iterable<Long?>) = flow {
        while (true) {
            val now = System.currentTimeMillis()
            emit(now)
            val waitMs = nextTickDelayMs(deadlines, now) ?: break
            delay(waitMs)
        }
    }
}
