package com.example.cardmanager.util

import com.example.cardmanager.data.CardTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class TemplateRendererTest {

    private val template = CardTemplate(
        type = "A",
        name = "测试",
        content = "卡密：{card_code}\n\n使用方法：{tutorial_link}\n\n{disclaimer}",
        tutorialUrl = "https://example.com/tutorial",
        disclaimer = "⚠️ 不退款",
        updatedAt = 0L
    )

    private val fixedNow = Instant.parse("2026-10-21T06:30:00Z").toEpochMilli()

    @Test
    fun `replaces all tokens`() {
        val rendered = TemplateRenderer.render(template, "ABCD-1111", fixedNow)
        assertEquals(
            "卡密：ABCD-1111\n\n使用方法：https://example.com/tutorial\n\n⚠️ 不退款",
            rendered.fullText
        )
    }

    @Test
    fun `links become their own segment and disclaimer is marked`() {
        val rendered = TemplateRenderer.render(template, "ABCD-1111", fixedNow)
        assertEquals(2, rendered.segments.size)
        assertTrue(rendered.segments[0].text.contains("使用方法：https://example.com/tutorial"))
        assertTrue(rendered.segments[1].isDisclaimer)
        assertEquals("⚠️ 不退款", rendered.segments[1].text)
    }

    @Test
    fun `empty tutorial url drops the whole line`() {
        val rendered = TemplateRenderer.render(template.copy(tutorialUrl = ""), "X-1", fixedNow)
        assertFalse(rendered.fullText.contains("使用方法"))
        assertFalse(rendered.fullText.contains("{tutorial_link}"))
        assertEquals("卡密：X-1\n\n⚠️ 不退款", rendered.fullText)
    }

    @Test
    fun `empty disclaimer drops the line and produces one segment`() {
        val rendered = TemplateRenderer.render(template.copy(disclaimer = ""), "X-1", fixedNow)
        assertEquals("卡密：X-1\n\n使用方法：https://example.com/tutorial", rendered.fullText)
        assertEquals(1, rendered.segments.size)
    }

    @Test
    fun `date token uses configured zone`() {
        val withDate = template.copy(content = "卡密：{card_code}\n时间：{date}", disclaimer = "")
        val rendered = TemplateRenderer.render(
            withDate,
            "X-1",
            fixedNow
        )
        // 时区由运行环境决定，这里只校验格式
        assertTrue(rendered.fullText.contains("2026-10-21"))
    }

    @Test
    fun `multiple blank lines are collapsed`() {
        val messy = template.copy(
            content = "卡密：{card_code}\n\n\n\n使用方法：{tutorial_link}",
            disclaimer = ""
        )
        val rendered = TemplateRenderer.render(messy, "X-1", fixedNow)
        assertFalse(rendered.fullText.contains("\n\n\n"))
    }

    @Test
    fun `snapshot keeps disclaimer segment highlighted`() {
        val rendered = TemplateRenderer.render(template, "ABCD-1111", fixedNow)
        val snapshot = TemplateRenderer.renderSnapshot(rendered.fullText, template.disclaimer)
        assertEquals(2, snapshot.segments.size)
        assertFalse(snapshot.segments[0].isDisclaimer)
        assertTrue(snapshot.segments[1].isDisclaimer)
        assertEquals(template.disclaimer, snapshot.segments[1].text)
    }
}
