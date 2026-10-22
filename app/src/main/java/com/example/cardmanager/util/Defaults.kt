package com.example.cardmanager.util

import com.example.cardmanager.data.CardTemplate
import com.example.cardmanager.data.CardType
import java.time.Instant

/** 首次启动写入的默认模板；之后只在缺失时补齐，不覆盖用户修改。 */
object Defaults {

    const val DEFAULT_DISCLAIMER = "⚠️ 卡密一经发出，充值后无法退换，请尽快使用"
    const val DEFAULT_TUTORIAL_A = "https://blog.fluxhub.ccwu.cc/posts/post-2/"

    fun template(type: String): CardTemplate {
        val isA = type == CardType.A
        return CardTemplate(
            type = type,
            name = if (isA) "类型 A 默认模板" else "类型 B 默认模板",
            content = if (isA) {
                "卡密：${TemplateRenderer.TOKEN_CARD}\n\n" +
                    "使用方法：${TemplateRenderer.TOKEN_LINK}\n\n" +
                    TemplateRenderer.TOKEN_DISCLAIMER
            } else {
                "卡密：${TemplateRenderer.TOKEN_CARD}\n\n" +
                    "激活地址：${TemplateRenderer.TOKEN_LINK}\n\n" +
                    TemplateRenderer.TOKEN_DISCLAIMER
            },
            tutorialUrl = if (isA) DEFAULT_TUTORIAL_A else "",
            disclaimer = DEFAULT_DISCLAIMER,
            updatedAt = Instant.now().toEpochMilli()
        )
    }

    fun templates(): List<CardTemplate> = CardType.ALL.map(::template)
}
