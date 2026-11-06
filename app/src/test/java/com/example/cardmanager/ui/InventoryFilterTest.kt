package com.example.cardmanager.ui

import com.example.cardmanager.data.CardCode
import com.example.cardmanager.data.CardStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class InventoryFilterTest {
    private val now = 1_000_000L
    private fun card(id: Long, expiry: Long? = null, status: String = CardStatus.UNUSED, batch: String? = null) =
        CardCode(id = id, code = "KEY-$id", type = "A", status = status, importedAt = 100, expiresAt = expiry, importBatchId = batch)

    @Test fun expiredUnusedIsNotAvailableButPendingRetainsDeliveryStatus() {
        val rows = listOf(card(1, now), card(2, now + 1), card(3, now - 1, CardStatus.GENERATED))
        assertEquals(listOf(2L), InventoryFilter(status = CardStatus.UNUSED).apply(rows, now).map { it.id })
        assertEquals(listOf(1L), InventoryFilter(status = CardStatus.EXPIRED).apply(rows, now).map { it.id })
        assertEquals(listOf(3L), InventoryFilter(status = CardStatus.GENERATED, expiry = "expired").apply(rows, now).map { it.id })
    }

    @Test fun combinesSearchExpiryAndExactBatchWithoutInferringDates() {
        val rows = listOf(card(1, now + 100, batch = "batch-a"), card(2, now + 100, batch = "batch-b"), card(3))
        assertEquals(listOf(1L), InventoryFilter(query = " key-1 ", expiry = "soon", batch = "batch-a").apply(rows, now).map { it.id })
        assertEquals(listOf(3L), InventoryFilter(batch = InventoryFilter.LEGACY_BATCH).apply(rows, now).map { it.id })
        assertEquals(listOf(3L), InventoryFilter(expiry = "none").apply(rows, now).map { it.id })
    }

    @Test fun soonExcludesExpiredAndNoDeadline() {
        val rows = listOf(card(1, now), card(2, now + 1), card(3), card(4, now + 86_400_001))
        assertEquals(listOf(2L), InventoryFilter(expiry = "soon").apply(rows, now).map { it.id })
        assertEquals(listOf(2L, 3L, 4L), InventoryFilter(expiry = "valid").apply(rows, now).map { it.id })
    }
}
