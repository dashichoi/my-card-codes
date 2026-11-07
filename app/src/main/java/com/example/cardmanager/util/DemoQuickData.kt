package com.example.cardmanager.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import com.example.cardmanager.data.QuickSnippet
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** 首次启动写入的快捷文案示例，覆盖纯文字、图文、置顶三类，方便直接体验列表与详情页。 */
object DemoQuickData {

    data class Demo(val title: String, val content: String, val pinned: Boolean, val pictures: List<Pair<String, List<Int>>>)

    val items: List<Demo> = listOf(
        Demo(
            title = "微信收款码",
            content = "收款码已更新，扫码后请备注订单号，24 小时内未付自动取消。",
            pinned = true,
            pictures = listOf(
                "收款" to listOf(0xFF1D9E75.toInt(), 0xFF9FE1CB.toInt()),
                "订单" to listOf(0xFF534AB7.toInt(), 0xFFCECBF6.toInt()),
                "备注" to listOf(0xFF378ADD.toInt(), 0xFFB5D4F4.toInt())
            )
        ),
        Demo(
            title = "售后说明",
            content = "虚拟商品一经售出不支持退款，遇到问题请在 24 小时内联系客服并提供订单截图。",
            pinned = true,
            pictures = emptyList()
        ),
        Demo(
            title = "通用发货话术",
            content = "你好，卡密已发送，请按教程完成兑换。兑换前请确认账号信息无误，兑换成功后不支持退换。",
            pinned = false,
            pictures = emptyList()
        ),
        Demo(
            title = "激活教程截图",
            content = "第一步打开设置，第二步进入兑换页，第三步粘贴卡密并提交。",
            pinned = false,
            pictures = listOf(
                "第一步" to listOf(0xFFD4537E.toInt(), 0xFFF4C0D1.toInt()),
                "第二步" to listOf(0xFFEF9F27.toInt(), 0xFFFAC775.toInt())
            )
        ),
        Demo(
            title = "账号交付清单",
            content = "已交付：账号密码、备用邮箱、密保问题。建议登录后立即修改密码并绑定自己的手机号。",
            pinned = false,
            pictures = listOf(
                "清单" to listOf(0xFF185FA5.toInt(), 0xFF85B7EB.toInt())
            )
        ),
        Demo(
            title = "续费提醒",
            content = "会员将于 3 天后到期，如需续费请回复「续费」，老用户享 9 折。",
            pinned = false,
            pictures = emptyList()
        ),
        Demo(
            title = "常见问题合集",
            content = "Q：卡密无效怎么办？\nA：先确认没有多余空格，仍失败请联系客服并提供截图。",
            pinned = false,
            pictures = listOf(
                "FAQ" to listOf(0xFF993C1D.toInt(), 0xFFF0997B.toInt())
            )
        ),
        Demo(
            title = "备用邮箱信息",
            content = "test-only@example.com / 密码 Test1234，仅用于验证码接收，登录后请自行修改。",
            pinned = false,
            pictures = emptyList()
        )
    )

    /** 画一张带渐变与标签的示例图，压缩成 JPEG 字节流供 ImageStore 入库。 */
    fun picture(label: String, colors: List<Int>): ByteArray {
        val width = 900
        val height = 600
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                colors.toIntArray(), null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 92f
            isFakeBoldText = true
        }
        canvas.drawText(label, 64f, height - 88f, text)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    /** 生成可入库的快捷文案；图片名由 ImageStore 计算并 pin 住，避免被清理任务回收。 */
    fun build(store: ImageStore, now: Long): List<QuickSnippet> = items.mapIndexed { index, demo ->
        val names = demo.pictures.map { (label, colors) ->
            store.importStream(ByteArrayInputStream(picture(label, colors)), true)
        }
        QuickSnippet(
            title = demo.title,
            content = demo.content,
            createdAt = now - index * 60_000L,
            updatedAt = now - index * 60_000L,
            imagesJson = ImageNames.encode(names),
            isPinned = demo.pinned
        )
    }
}
