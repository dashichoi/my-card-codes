package com.example.cardmanager.util

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class ExpiryTextTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    @Test fun pastedDateKeepsExactSeconds() {
        val expected = LocalDateTime.of(2026, 12, 5, 13, 29, 5).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expected, ExpiryText.parse("到期 2026/12/5 13:29:05", zone))
        assertEquals(expected, ExpiryText.parse("2026/12/5 13:29:05", zone))
        assertEquals("2026/12/5 13:29:05", ExpiryText.format(expected, zone))
    }
    @Test fun invalidDateDoesNotSilentlyRollForward() {
        for (s in listOf("到期 2026/2/30 13:29:05", "2026/12/5 25:29:05", "abc")) {
            try { ExpiryText.parse(s, zone); fail("Should reject $s") }
            catch (_: IllegalArgumentException) { }
        }
    }
}
