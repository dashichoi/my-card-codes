package com.example.cardmanager.ui.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.RectF
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageView
import kotlin.math.min

/** 本地图片预览：以手指为中心缩放，放大后拖动，双击还原。 */
class ZoomImageView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    AppCompatImageView(context, attrs) {
    private val transform = Matrix()
    private val bounds = RectF()
    private var fittedWidth = 0
    private var fittedHeight = 0
    private var fittedDrawable: android.graphics.drawable.Drawable? = null
    private var zoom = 1f

    private val scaler = ScaleGestureDetector(context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                scaleTo(zoom * detector.scaleFactor, detector.focusX, detector.focusY)
                return true
            }
        })

    private val gestures = GestureDetector(context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                performClick()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                scaleTo(if (zoom > 1.01f) 1f else 2.5f, e.x, e.y)
                return true
            }

            override fun onScroll(first: MotionEvent?, current: MotionEvent,
                distanceX: Float, distanceY: Float): Boolean {
                if (zoom > 1f && !scaler.isInProgress && current.pointerCount == 1) {
                    transform.postTranslate(-distanceX, -distanceY)
                    constrain()
                }
                return true
            }
        })

    init {
        scaleType = ScaleType.MATRIX
        isClickable = true
        isFocusable = true
    }

    override fun onDraw(canvas: Canvas) {
        // Coil 可能在布局完成后才设置图片，首次绘制时统一计算适配矩阵。
        if (width != fittedWidth || height != fittedHeight || drawable !== fittedDrawable) {
            fit()
        }
        super.onDraw(canvas)
    }

    private fun fit() {
        fittedWidth = width
        fittedHeight = height
        fittedDrawable = drawable
        val image = drawable ?: return
        if (width <= 0 || height <= 0 || image.intrinsicWidth <= 0 || image.intrinsicHeight <= 0) return
        zoom = 1f
        val scale = min(width.toFloat() / image.intrinsicWidth, height.toFloat() / image.intrinsicHeight)
        transform.setScale(scale, scale)
        transform.postTranslate((width - image.intrinsicWidth * scale) / 2f,
            (height - image.intrinsicHeight * scale) / 2f)
        imageMatrix = transform
    }

    private fun scaleTo(requested: Float, x: Float, y: Float) {
        if (drawable == null) return
        val next = requested.coerceIn(1f, 6f)
        val factor = next / zoom
        zoom = next
        transform.postScale(factor, factor, x, y)
        constrain()
    }

    private fun constrain() {
        val image = drawable ?: return
        bounds.set(0f, 0f, image.intrinsicWidth.toFloat(), image.intrinsicHeight.toFloat())
        transform.mapRect(bounds)
        val dx = when {
            bounds.width() <= width -> (width - bounds.width()) / 2f - bounds.left
            bounds.left > 0 -> -bounds.left
            bounds.right < width -> width - bounds.right
            else -> 0f
        }
        val dy = when {
            bounds.height() <= height -> (height - bounds.height()) / 2f - bounds.top
            bounds.top > 0 -> -bounds.top
            bounds.bottom < height -> height - bounds.bottom
            else -> 0f
        }
        transform.postTranslate(dx, dy)
        imageMatrix = transform
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (drawable == null) return super.onTouchEvent(event)
        parent?.requestDisallowInterceptTouchEvent(event.actionMasked != MotionEvent.ACTION_UP &&
            event.actionMasked != MotionEvent.ACTION_CANCEL)
        scaler.onTouchEvent(event)
        gestures.onTouchEvent(event)
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}
