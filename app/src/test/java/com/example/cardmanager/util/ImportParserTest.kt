package com.example.cardmanager.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportParserTest {

    @Test
    fun `trims and ignores blank lines`() {
        val raw = "  ABCD-1111  \n\nABCD-2222\n   \n\tABCD-3333\n"
        val result = ImportParser.parse(raw)
        assertEquals(listOf("ABCD-1111", "ABCD-2222", "ABCD-3333"), result.codes)
        assertEquals(3, result.totalLines)
        assertEquals(3, result.blankLines)
    }

    @Test
    fun `removes duplicates inside the pasted batch keeping order`() {
        val raw = "A-1\nA-2\nA-1\n"
        val result = ImportParser.parse(raw)
        assertEquals(listOf("A-1", "A-2"), result.codes)
        assertEquals(3, result.totalLines)
    }

    @Test
    fun `handles windows line endings and bom`() {
        val raw = "\uFEFFC-1\r\nC-2\r\n"
        val result = ImportParser.parse(raw)
        assertEquals(listOf("C-1", "C-2"), result.codes)
    }

    @Test
    fun `full width spaces around code are removed`() {
        val result = ImportParser.parse("　D-1　\n")
        assertTrue(result.codes.single() == "D-1")
    }

    @Test
    fun `empty input produces nothing`() {
        val result = ImportParser.parse("\n\n   \n")
        assertTrue(result.codes.isEmpty())
        assertEquals(0, result.totalLines)
    }
}
