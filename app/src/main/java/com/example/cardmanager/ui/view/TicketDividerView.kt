package com.example.cardmanager.ui.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.example.cardmanager.R

/** A real perforation line; shape=line backgrounds are clipped in a one-dp view. */
class TicketDividerView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val d = resources.displayMetrics.density
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.outline)
        strokeWidth = d
        style = Paint.Style.STROKE
    }
    private val paper = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.surface)
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val y = height / 2f
        outline.pathEffect = DashPathEffect(floatArrayOf(3*d, 3*d), 0f)
        canvas.drawLine(0f, y, width.toFloat(), y, outline)
        outline.pathEffect = null
        for (x in floatArrayOf(0f, width.toFloat())) {
            canvas.drawCircle(x, y, 5*d, paper)
            canvas.drawCircle(x, y, 5*d, outline)
        }
    }
}
