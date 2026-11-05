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

    fun clock() = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(1_000)
        }
    }
}
