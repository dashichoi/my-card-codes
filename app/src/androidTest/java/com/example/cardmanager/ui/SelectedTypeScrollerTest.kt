package com.example.cardmanager.ui

import android.content.Intent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.MainActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SelectedTypeScrollerTest {
    @Test fun changedSelectionRevealsWholeChildWithMinimalMovement() = withStrip { strip ->
        strip.update { scroller.reveal("F", keys) }
        strip.check { assertVisible("F"); assertEquals(300, scroll.scrollX) }
        strip.update { scroller.reveal("E", keys) }
        strip.check { assertVisible("E"); assertEquals(300, scroll.scrollX) }
        strip.update { scroller.reveal("B", keys) }
        strip.check { assertVisible("B"); assertEquals(100, scroll.scrollX) }
    }

    @Test fun routineRefreshDoesNotUndoUsersHorizontalScrollButReturnDoes() = withStrip { strip ->
        strip.update { scroller.reveal("F", keys) }
        strip.update { scroll.scrollTo(0, 0); scroller.reveal("F", keys) }
        strip.check { assertEquals(0, scroll.scrollX) }
        strip.update { scroller.reveal("F", keys, force = true) }
        strip.check { assertVisible("F") }
    }

    @Test fun changedOrderRevealsSameSelectionAfterNewLayout() = withStrip { strip ->
        strip.update { scroller.reveal("A", keys) }
        strip.update {
            val first = row.getChildAt(0)
            row.removeView(first)
            row.addView(first)
            scroller.reveal("A", listOf("B", "C", "D", "E", "F", "A"))
        }
        strip.check { assertVisible("A"); assertEquals(300, scroll.scrollX) }
    }

    @Test fun newerSelectionCancelsOlderPostedReveal() = withStrip { strip ->
        strip.update {
            scroll.positions.clear()
            scroller.reveal("F", keys)
            scroller.reveal("A", keys)
        }
        strip.check {
            assertVisible("A")
            assertTrue("Stale posted selection must never move the viewport", scroll.positions.none { it > 0 })
        }
    }

    @Test fun revealAccountsForViewportPadding() = withStrip { strip ->
        strip.update {
            scroll.setPadding(16, 0, 16, 0)
            scroller.reveal("F", keys)
        }
        strip.check { assertVisible("F"); assertEquals(332, scroll.scrollX) }
    }

    @Test fun missingSelectionDoesNotMoveViewport() = withStrip { strip ->
        strip.update { scroll.scrollTo(100, 0); scroller.reveal("missing", keys) }
        strip.check { assertEquals(100, scroll.scrollX) }
    }

    @Test fun revealAccountsForRowPaddingAndChildMargins() = withStrip { strip ->
        strip.update {
            scroll.setPadding(16, 0, 16, 0)
            // HorizontalScrollView clamps range to content width; use content padding
            // (as supported by the helper) rather than an unscrollable external margin.
            row.setPadding(12, 0, 20, 0)
            row.getChildAt(5).layoutParams = LinearLayout.LayoutParams(100, 60).apply {
                leftMargin = 8
                rightMargin = 10
            }
            scroller.reveal("F", keys)
        }
        strip.check {
            assertVisible("F")
            val selectedRight = row.left + row.getChildAt(5).right
            assertEquals(selectedRight - scroll.width + scroll.paddingRight, scroll.scrollX)
        }
    }

    @Test fun childWiderThanViewportAlignsItsLeadingEdge() = withStrip { strip ->
        strip.update {
            row.getChildAt(0).layoutParams = LinearLayout.LayoutParams(500, 60)
            scroller.reveal("F", keys)
        }
        strip.update { scroller.reveal("A", keys) }
        strip.check { assertEquals(row.left + row.getChildAt(0).left, scroll.scrollX) }
    }

    private fun withStrip(test: (Strip) -> Unit) {
        val i = InstrumentationRegistry.getInstrumentation()
        val activity = i.startActivitySync(Intent(i.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        lateinit var strip: Strip
        try {
            i.runOnMainSync {
                val scroll = RecordingScroll(activity)
                val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                scroll.addView(row, FrameLayout.LayoutParams(-2, 60))
                val keys = listOf("A", "B", "C", "D", "E", "F")
                keys.forEach { key ->
                    row.addView(View(activity).apply { tag = key }, LinearLayout.LayoutParams(100, 60))
                }
                activity.setContentView(FrameLayout(activity).apply {
                    addView(scroll, FrameLayout.LayoutParams(300, 80))
                })
                strip = Strip(scroll, row, keys, SelectedTypeScroller(scroll, row))
            }
            i.waitForIdleSync()
            test(strip)
        } finally {
            i.runOnMainSync { activity.finish() }
        }
    }

    private class RecordingScroll(activity: MainActivity) : HorizontalScrollView(activity) {
        val positions = mutableListOf<Int>()
        override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
            super.onScrollChanged(l, t, oldl, oldt)
            positions.add(l)
        }
    }

    private class Strip(
        val scroll: RecordingScroll,
        val row: LinearLayout,
        val keys: List<String>,
        val scroller: SelectedTypeScroller
    ) {
        fun update(action: Strip.() -> Unit) {
            val i = InstrumentationRegistry.getInstrumentation()
            i.runOnMainSync { action() }
            i.waitForIdleSync()
            i.waitForIdleSync()
        }
        fun check(assertions: Strip.() -> Unit) =
            InstrumentationRegistry.getInstrumentation().runOnMainSync { assertions() }

        fun assertVisible(key: String) {
            val child = (0 until row.childCount).map(row::getChildAt).first { it.tag == key }
            assertTrue("$key left edge must be visible", row.left + child.left >= scroll.scrollX + scroll.paddingLeft)
            assertTrue("$key right edge must be visible", row.left + child.right <= scroll.scrollX + scroll.width - scroll.paddingRight)
        }
    }
}
