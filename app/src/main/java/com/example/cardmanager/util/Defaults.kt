package com.example.cardmanager.util

import com.example.cardmanager.data.CardTemplate
import java.time.Instant

/** 新增类型时写入的默认模板；只在缺失时补齐，不覆盖用户修改。 */
object Defaults {

    const val DEFAULT_DISCLAIMER = "⚠️ 卡密一经发出，充值后无法退换，请尽快使用"

    fun template(type: String, typeName: String): CardTemplate = CardTemplate(
        type = type,
        name = "$typeName 模板",
        content = "卡密：${TemplateRenderer.TOKEN_CARD}\n\n" +
            "使用方法：${TemplateRenderer.TOKEN_LINK}\n\n" +
            TemplateRenderer.TOKEN_DISCLAIMER,
        tutorialUrl = "",
        disclaimer = DEFAULT_DISCLAIMER,
        updatedAt = Instant.now().toEpochMilli()
    )
}
