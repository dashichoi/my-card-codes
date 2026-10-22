package com.example.cardmanager.ui.view

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.style.ReplacementSpan

/**
 * 给卡密加圆角底色，比 BackgroundColorSpan 更接近设计稿里的「胶囊」效果。
 * 只影响显示，复制出去的仍然是纯文本。
 */
class PillSpan(
    private val background: Int,
    private val foreground: Int,
    private val horizontalPadding: Float,
    private val verticalPadding: Float,
    private val radius: Float
) : ReplacementSpan() {

    override fun getSize(
        paint: Paint,
        text: CharSequence,
        start: Int,
        end: Int,
        fm: Paint.FontMetricsInt?
    ): Int = (paint.measureText(text, start, end) + horizontalPadding * 2).toInt()

    override fun draw(
        canvas: Canvas,
        text: CharSequence,
        start: Int,
        end: Int,
        x: Float,
        top: Int,
        y: Int,
        bottom: Int,
        paint: Paint
    ) {
        val fm = paint.fontMetrics
        val width = paint.measureText(text, start, end)
        val rect = RectF(
            x,
            y + fm.ascent - verticalPadding,
            x + width + horizontalPadding * 2,
            y + fm.descent + verticalPadding
        )
        val previous = paint.color
        paint.color = background
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.color = foreground
        canvas.drawText(text, start, end, x + horizontalPadding, y.toFloat(), paint)
        paint.color = previous
    }
}
