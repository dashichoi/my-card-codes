package com.example.cardmanager.util

import com.example.cardmanager.data.CardCode
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.data.CardTemplate
import com.example.cardmanager.data.DeliveryRecord
import com.example.cardmanager.data.DeliveryStatus
import com.example.cardmanager.data.QuickSnippet
import com.example.cardmanager.repository.BackupData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupJsonTest {

    private val data = BackupData(
        exportedAt = 1_700_000_000_000,
        cardCodes = listOf(
            CardCode(id = 1, code = "AAA-1111", type = "A", status = CardStatus.UNUSED),
            CardCode(id = 2, code = "BBB-2222", type = "B", status = CardStatus.SHIPPED)
        ),
        templates = listOf(
            CardTemplate("A", "A 模板", "卡密：{card_code}", "", "免责", 1L)
        ),
        deliveryRecords = listOf(
            DeliveryRecord(
                id = 1,
                cardCodeId = 2,
                code = "BBB-2222",
                type = "B",
                content = "卡密：BBB-2222",
                createdAt = 1_700_000_000_000,
                status = DeliveryStatus.SHIPPED
            )
        ),
        quickSnippets = listOf(
            QuickSnippet(
                id = 1,
                title = "常用问候",
                content = "在的，稍等哈",
                createdAt = 1_700_000_000_000,
                updatedAt = 1_700_000_100_000
            )
        )
    )

    @Test
    fun `round trip keeps codes templates and records`() {
        val decoded = BackupJson.decode(BackupJson.encode(data))
        assertEquals(2, decoded.cardCodes.size)
        assertEquals("AAA-1111", decoded.cardCodes.first().code)
        assertEquals(CardStatus.SHIPPED, decoded.cardCodes.last().status)
        assertEquals(1, decoded.templates.size)
        assertEquals(1, decoded.deliveryRecords.size)
        assertEquals("B", decoded.deliveryRecords.first().type)
        assertEquals(1, decoded.quickSnippets.size)
        assertEquals("在的，稍等哈", decoded.quickSnippets.first().content)
    }

    @Test
    fun `old backups without quick snippets still decode`() {
        val decoded = BackupJson.decode(
            """{"app":"cardmanager","version":1,"cardCodes":[],"templates":[],"deliveryRecords":[]}"""
        )
        assertTrue(decoded.quickSnippets.isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects foreign files`() {
        BackupJson.decode("""{"app":"other","version":1}""")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects newer versions`() {
        BackupJson.decode("""{"app":"cardmanager","version":99}""")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects broken json`() {
        BackupJson.decode("{not json")
    }

    @Test
    fun `tolerates missing optional fields`() {
        val decoded = BackupJson.decode(
            """{"app":"cardmanager","version":1,"cardCodes":[{"code":"X-1","type":"A"}],"templates":[],"deliveryRecords":[]}"""
        )
        assertEquals(1, decoded.cardCodes.size)
        assertEquals(CardStatus.UNUSED, decoded.cardCodes.single().status)
        assertTrue(decoded.cardCodes.single().importedAt > 0)
    }

    @Test fun `image only pinned snippets survive backup json`() {
        val images = ImageNames.encode(listOf("a".repeat(64) + ".png"))
        val backup = data.copy(quickSnippets = listOf(QuickSnippet(
            title = "图片", content = "", createdAt = 1, updatedAt = 2, imagesJson = images, isPinned = true
        )))
        val snippet = BackupJson.decode(BackupJson.encode(backup)).quickSnippets.single()
        assertEquals(images, snippet.imagesJson)
        assertTrue(snippet.isPinned)
    }
    @Test fun `v7 preserves batch and archived type metadata`() {
        val source = data.copy(
            cardCodes = listOf(CardCode(code = "batch", type = "Z", importBatchId = "stable-batch", importedAt = 123)),
            types = listOf(com.example.cardmanager.data.CardTypeEntity("Z", "Archived name", 1, 123, true))
        )
        assertEquals(BackupJson.VERSION, source.version)
        val restored = BackupJson.decode(BackupJson.encode(source))
        assertEquals(BackupJson.VERSION, restored.version)
        assertEquals("stable-batch", restored.cardCodes.single().importBatchId)
        assertEquals(123L, restored.cardCodes.single().importedAt)
        assertEquals("Archived name", restored.types.single().name)
        assertTrue(restored.types.single().isArchived)
    }

    @Test fun `v6 defaults to active types and unknown batch`() {
        val restored = BackupJson.decode("""{"app":"cardmanager","version":6,"types":[{"key":"A","name":"Name"}],"cardCodes":[{"code":"legacy","type":"A","importedAt":123}]}""")
        assertEquals(null, restored.cardCodes.single().importBatchId)
        assertEquals(false, restored.types.single().isArchived)
    }
}
