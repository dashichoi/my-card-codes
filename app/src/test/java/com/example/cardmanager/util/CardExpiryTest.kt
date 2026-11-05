package com.example.cardmanager.util

import com.example.cardmanager.data.CardCode
import com.example.cardmanager.repository.BackupData
import org.junit.Assert.*
import org.junit.Test

class CardExpiryTest {
    @Test fun deadlineIsInclusiveAndWarningStartsAt24Hours() {
        assertFalse(CardExpiry.isExpired(1001, 1000))
        assertTrue(CardExpiry.isExpired(1000, 1000))
        assertFalse(CardExpiry.isExpired(null, 1000))
        assertTrue(CardExpiry.isSoon(1000 + 86_400_000, 1000))
        assertFalse(CardExpiry.isSoon(1000 + 86_400_001, 1000))
        assertEquals("已过期", CardExpiry.label(1000, 1000))
        assertEquals("即将到期 · 不足 1 分钟", CardExpiry.label(1001, 1000))
    }

    @Test fun fixedDeadlineSurvivesBackupRoundTrip() {
        val cards = listOf(CardCode(code = "fixed", type = "A", expiresAt = 123456L),
            CardCode(code = "unlimited", type = "A"))
        val backup = BackupData(exportedAt = 1, cardCodes = cards, templates = emptyList(), deliveryRecords = emptyList())
        assertEquals(cards, BackupJson.decode(BackupJson.encode(backup)).cardCodes)
    }
}
