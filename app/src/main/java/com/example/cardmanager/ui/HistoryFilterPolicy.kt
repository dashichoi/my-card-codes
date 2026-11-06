package com.example.cardmanager.ui

import com.example.cardmanager.data.DeliveryRecord
import java.util.Calendar

enum class HistoryDateFilter(val label: String) { ALL("全部日期"), TODAY("今天"), WEEK("最近 7 天"), MONTH("最近 30 天") }
data class HistoryFilters(val status: String? = null, val date: HistoryDateFilter = HistoryDateFilter.ALL)

object HistoryFilterPolicy {
    fun matches(record: DeliveryRecord, filters: HistoryFilters, now: Long = System.currentTimeMillis()): Boolean {
        if (filters.status != null && record.status != filters.status) return false
        if (filters.date == HistoryDateFilter.ALL) return true
        val start = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, when (filters.date) { HistoryDateFilter.WEEK -> -6; HistoryDateFilter.MONTH -> -29; else -> 0 })
        }.timeInMillis
        return record.createdAt in start..now
    }
}
