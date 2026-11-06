package com.example.cardmanager.ui

import com.example.cardmanager.data.DeliveryRecord
import com.example.cardmanager.data.DeliveryStatus
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

class HistoryFilterPolicyTest {
    private val now = Calendar.getInstance().apply { set(2026, Calendar.NOVEMBER, 6, 12, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    private fun record(time: Long = now, status: String = DeliveryStatus.PENDING) = DeliveryRecord(
        cardCodeId = 1, code = "CODE", type = "type", content = "snapshot", createdAt = time, status = status
    )
    @Test fun statusAndDateComposeWithoutChangingSnapshot() {
        val pending = record()
        assertTrue(HistoryFilterPolicy.matches(pending, HistoryFilters(DeliveryStatus.PENDING, HistoryDateFilter.TODAY), now))
        assertFalse(HistoryFilterPolicy.matches(pending, HistoryFilters(DeliveryStatus.SHIPPED), now))
        assertEquals("snapshot", pending.content)
    }
    @Test fun dateWindowsUseLocalCalendarDayAndExcludeFuture() {
        val midnight = Calendar.getInstance().apply { timeInMillis = now; set(Calendar.HOUR_OF_DAY, 0) }.timeInMillis
        assertTrue(HistoryFilterPolicy.matches(record(midnight), HistoryFilters(date = HistoryDateFilter.TODAY), now))
        assertFalse(HistoryFilterPolicy.matches(record(midnight - 1), HistoryFilters(date = HistoryDateFilter.TODAY), now))
        assertFalse(HistoryFilterPolicy.matches(record(now + 1), HistoryFilters(date = HistoryDateFilter.WEEK), now))
        assertTrue(HistoryFilterPolicy.matches(record(midnight - 6 * 86_400_000L), HistoryFilters(date = HistoryDateFilter.WEEK), now))
        assertFalse(HistoryFilterPolicy.matches(record(midnight - 7 * 86_400_000L), HistoryFilters(date = HistoryDateFilter.WEEK), now))
    }
}
