package com.example.cardmanager.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.ui.view.ZoomImageView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ZoomImageViewTest {
    @Test fun twoFingerPinchEnlargesImageAndCapsMaximumZoom() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val bitmap = Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888)
            val output = Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888)
            val view = ZoomImageView(InstrumentationRegistry.getInstrumentation().targetContext)
            view.setImageBitmap(bitmap)
            view.layout(0, 0, 1000, 1000)
            view.draw(Canvas(output))
            val down = SystemClock.uptimeMillis()
            var time = down
            fun send(action: Int, xs: List<Float>) {
                time += 32
                val properties = xs.mapIndexed { index, _ -> MotionEvent.PointerProperties().apply {
                    id = index; toolType = MotionEvent.TOOL_TYPE_FINGER
                } }.toTypedArray()
                val coordinates = xs.map { x -> MotionEvent.PointerCoords().apply {
                    this.x = x; y = 500f; pressure = 1f; size = 1f
                } }.toTypedArray()
                MotionEvent.obtain(down, time, action, xs.size, properties, coordinates,
                    0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0).let {
                    view.dispatchTouchEvent(it); it.recycle()
                }
            }
            send(MotionEvent.ACTION_DOWN, listOf(300f))
            send(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), listOf(300f, 700f))
            send(MotionEvent.ACTION_MOVE, listOf(250f, 750f))
            send(MotionEvent.ACTION_MOVE, listOf(150f, 850f))
            send(MotionEvent.ACTION_MOVE, listOf(50f, 950f))
            fun width(): Float = RectF(0f, 0f, view.drawable.intrinsicWidth.toFloat(),
                view.drawable.intrinsicHeight.toFloat()).also { view.imageMatrix.mapRect(it) }.width()
            assertTrue("Pinch must enlarge the image", width() > 1000f)
            send(MotionEvent.ACTION_MOVE, listOf(-4500f, 5500f))
            assertTrue("Zoom must remain bounded", width() <= 6000.1f)
            send(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), listOf(-4500f, 5500f))
            send(MotionEvent.ACTION_UP, listOf(-4500f))
            bitmap.recycle(); output.recycle()
        }
    }

    @Test fun doubleTapZoomsDragStaysBoundedAndDoubleTapRestores() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val bitmap = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
            val output = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
            val view = ZoomImageView(InstrumentationRegistry.getInstrumentation().targetContext)
            view.setImageBitmap(bitmap)
            view.layout(0, 0, 400, 400)
            view.draw(Canvas(output))
            fun rect(): RectF = RectF(0f, 0f, view.drawable.intrinsicWidth.toFloat(),
                view.drawable.intrinsicHeight.toFloat()).also { view.imageMatrix.mapRect(it) }
            var time = SystemClock.uptimeMillis()
            fun event(action: Int, x: Float, y: Float, step: Long = 20) {
                time += step
                MotionEvent.obtain(time, time, action, x, y, 0).let {
                    view.dispatchTouchEvent(it)
                    it.recycle()
                }
            }
            fun doubleTap() {
                event(MotionEvent.ACTION_DOWN, 200f, 200f, 400)
                event(MotionEvent.ACTION_UP, 200f, 200f)
                event(MotionEvent.ACTION_DOWN, 200f, 200f, 80)
                event(MotionEvent.ACTION_UP, 200f, 200f)
            }
            assertEquals(400f, rect().width(), 0.1f)
            assertEquals(100f, rect().top, 0.1f)
            doubleTap()
            assertEquals(1000f, rect().width(), 0.1f)
            event(MotionEvent.ACTION_DOWN, 200f, 200f, 400)
            event(MotionEvent.ACTION_MOVE, 390f, 390f)
            event(MotionEvent.ACTION_MOVE, 399f, 399f)
            event(MotionEvent.ACTION_UP, 399f, 399f)
            assertTrue(rect().left <= 0f)
            assertTrue(rect().right >= 400f)
            assertTrue(rect().top <= 0f)
            assertTrue(rect().bottom >= 400f)
            doubleTap()
            assertEquals(400f, rect().width(), 0.1f)
            assertEquals(100f, rect().top, 0.1f)
            bitmap.recycle()
            output.recycle()
        }
    }
}
