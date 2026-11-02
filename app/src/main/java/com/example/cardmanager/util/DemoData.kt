package com.example.cardmanager.util

import com.example.cardmanager.data.CardTemplate

/** Visible sample cards for exercising the shipping flow, added once per installation. */
object DemoData {
    const val TYPE_NAME = "测试卡密"
    val codes = listOf("TEST-ONLY-001", "TEST-ONLY-002", "TEST-ONLY-003")

    fun template(type: String) = CardTemplate(
        type = type,
        name = "测试发货模板",
        content = "【测试数据】\n卡密：${TemplateRenderer.TOKEN_CARD}\n\n${TemplateRenderer.TOKEN_DISCLAIMER}",
        tutorialUrl = "",
        disclaimer = "此卡密仅用于体验发货流程，不可实际充值。",
        updatedAt = System.currentTimeMillis()
    )
}
