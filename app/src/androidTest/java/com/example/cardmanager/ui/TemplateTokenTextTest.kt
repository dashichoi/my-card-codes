package com.example.cardmanager.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TemplateTokenTextTest {
    @Test fun friendlyLabelsRoundTripWithoutChangingLiteralChineseText() {
        val raw = "请保留普通文字【本次卡密】\n卡密：{card_code}\n{tutorial_link}\n{disclaimer}\n{date}"
        val display = TemplateTokenText.display(raw)
        assertFalse(display.toString().contains("{card_code}"))
        assertTrue(display.toString().contains("【教程链接】"))
        assertEquals(raw, TemplateTokenText.storage(display))
        display.insert(0, "新前缀")
        assertEquals("新前缀$raw", TemplateTokenText.storage(display))
    }
    @Test fun aPartiallyEditedLabelDoesNotSilentlyBecomeAnAutomaticToken() {
        val display = TemplateTokenText.display("{card_code}")
        display.replace(1, 2, "别")
        assertFalse(TemplateTokenText.storage(display).contains("{card_code}"))
    }
}
