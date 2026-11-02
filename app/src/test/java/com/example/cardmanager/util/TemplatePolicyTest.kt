package com.example.cardmanager.util

import com.example.cardmanager.data.CardTemplate
import org.junit.Assert.*
import org.junit.Test

class TemplatePolicyTest {
    private val shared = CardTemplate(TemplatePolicy.SHARED, "通用模板", "公共 {card_code}", "公共链接", "公共声明", 1)
    private val local = CardTemplate("A", "A模板", "旧正文 {card_code}", "旧链接", "旧声明", 2)

    @Test fun legacyTemplateRemainsIndependent() {
        assertEquals(local, TemplatePolicy.resolve(local, shared))
    }
    @Test fun eachFieldCanInheritIndependently() {
        val result = TemplatePolicy.resolve(local.copy(inheritContent = true, inheritDisclaimer = true), shared)
        assertEquals(shared.content, result.content)
        assertEquals(local.tutorialUrl, result.tutorialUrl)
        assertEquals(shared.disclaimer, result.disclaimer)
        assertEquals("A", result.type)
    }
    @Test fun emptyIndependentLinkStaysEmpty() {
        assertEquals("", TemplatePolicy.resolve(local.copy(tutorialUrl = "", inheritContent = true), shared).tutorialUrl)
    }
    @Test fun updatedSharedValuesAppearWithoutCopying() {
        val following = local.copy(inheritContent = true, inheritTutorial = true, inheritDisclaimer = true)
        assertEquals("新正文", TemplatePolicy.resolve(following, shared.copy(content = "新正文")).content)
    }
    @Test fun missingSharedRowNeverErasesExistingValues() {
        val following = local.copy(inheritContent = true)
        assertEquals(following, TemplatePolicy.resolve(following, null))
    }
    @Test fun backupPreservesSharedTemplateAndFlags() {
        val data = com.example.cardmanager.repository.BackupData(exportedAt = 1,
            cardCodes = emptyList(), templates = listOf(shared, local.copy(inheritTutorial = true)), deliveryRecords = emptyList())
        val restored = BackupJson.decode(BackupJson.encode(data))
        assertEquals(data.templates, restored.templates)
        assertFalse(restored.types.any { it.key == TemplatePolicy.SHARED })
    }
    @Test fun backupKeepsEmptyRawBodyWhenItFollowsShared() {
        val inherited = local.copy(content = "", inheritContent = true)
        val data = com.example.cardmanager.repository.BackupData(exportedAt = 1,
            cardCodes = emptyList(), templates = listOf(shared, inherited), deliveryRecords = emptyList())
        assertEquals(data.templates, BackupJson.decode(BackupJson.encode(data)).templates)
    }
}
