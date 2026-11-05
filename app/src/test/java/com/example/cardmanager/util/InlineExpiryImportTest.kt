package com.example.cardmanager.util

import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class InlineExpiryImportTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    @Test fun splitsPerLineWithoutSavingTimestampAsPartOfCode() {
        val result = ImportParser.parse(" QA-ONE----2026/12/5 11:22:01\r\nQA-TWO----2026/12/5 13:19:19 \n", zone = zone)
        assertEquals(listOf("QA-ONE", "QA-TWO"), result.codes)
        assertEquals(listOf("2026/12/5 11:22:01", "2026/12/5 13:19:19"), result.entries.map { ExpiryText.format(it.expiresAt!!, zone) })
    }
    @Test fun lineDeadlineOverridesBatchDefaultAndPlainLinesInheritIt() {
        val fallback = ExpiryText.parse("2026/12/6 00:00:00", zone)
        val result = ImportParser.parse("A----2026/12/5 13:19:19\nB", fallback, zone)
        assertEquals(ExpiryText.parse("2026/12/5 13:19:19", zone), result.entries[0].expiresAt)
        assertEquals(fallback, result.entries[1].expiresAt)
        assertNull(ImportParser.parse("C").entries.single().expiresAt)
    }
    @Test fun duplicateCodesDeduplicateByCodeNotByWholeLine() {
        val result = ImportParser.parse("A----2026/12/5 13:19:19\nA----2026/12/5 13:19:19", zone = zone)
        assertEquals(listOf("A"), result.codes)
        assertEquals(2, result.totalLines)
    }
    @Test fun malformedOrConflictingDatesIdentifyTheLine() {
        for (raw in listOf("OK\nA----garbage", "OK\nA----", "OK\n----2026/12/5 13:19:19",
            "A----2026/12/5 11:22:01\nA----2026/12/5 13:19:19")) {
            try { ImportParser.parse(raw, zone = zone); fail("Should reject malformed batch") }
            catch (e: IllegalArgumentException) { assertTrue(e.message.orEmpty().contains("第 2 行")) }
        }
    }
}
