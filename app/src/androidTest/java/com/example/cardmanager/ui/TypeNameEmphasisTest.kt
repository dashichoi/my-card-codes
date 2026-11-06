package com.example.cardmanager.ui

import android.content.Intent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.MainActivity
import com.example.cardmanager.R
import com.example.cardmanager.ui.view.TypeCardView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TypeNameEmphasisTest {
    @Test fun deliveryNameDominatesCountsAndLongNameIsNotTruncated() {
        val i = InstrumentationRegistry.getInstrumentation()
        val activity = i.startActivitySync(Intent(i.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        try {
            i.runOnMainSync {
                val card = TypeCardView(activity)
                val name = "长期会员专用类型名称"
                card.bind("QA", name, 1234, 12, 34, true)
                val title = card.findViewById<TextView>(R.id.typeName)
                val count = card.findViewById<TextView>(R.id.count)
                val scaled = activity.resources.displayMetrics.scaledDensity
                assertTrue("Name must be at least 20sp", title.textSize / scaled >= 19.9f)
                assertTrue("Name must dominate counts", title.textSize > count.textSize)
                assertTrue("Counts should remain secondary", count.textSize / scaled <= 16.1f)
                val width = (172 * activity.resources.displayMetrics.density).toInt()
                card.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                card.layout(0, 0, width, card.measuredHeight)
                assertEquals(name.length, title.layout.getLineEnd(title.lineCount - 1))
                assertEquals(0, title.layout.getEllipsisCount(title.lineCount - 1))
                assertTrue(title.lineCount > 1)
                assertTrue(title.bottom <= card.height)
                assertTrue("Selected card has strong outline", card.strokeWidth >=
                    (2 * activity.resources.displayMetrics.density).toInt())
                val selectedNameWidth = title.width
                card.bind("QA", name, 1234, 12, 34, false)
                card.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                card.layout(0, 0, width, card.measuredHeight)
                assertEquals("Selecting a type must not squeeze and reflow its name",
                    selectedNameWidth, title.width)
            }
        } finally {
            i.runOnMainSync { activity.finish() }
        }
    }

    @Test fun inventoryNameIsLargeAndSelectionHasDistinctBackground() {
        val i = InstrumentationRegistry.getInstrumentation()
        val activity = i.startActivitySync(Intent(i.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        try {
            i.runOnMainSync { activity.openInventory("A") }
            var ready = false
            for (attempt in 0 until 60) {
                i.runOnMainSync {
                    ready = (activity.findViewById<LinearLayout>(R.id.typeTabRow)?.childCount ?: 0) >= 2
                }
                if (ready) break
                Thread.sleep(100)
            }
            assertTrue("Inventory tabs ready", ready)
            i.runOnMainSync {
                val row = activity.findViewById<LinearLayout>(R.id.typeTabRow)
                val selected = (0 until row.childCount).map { row.getChildAt(it) as LinearLayout }
                    .first { it.isSelected }
                val titleRow = selected.getChildAt(0) as LinearLayout
                val title = titleRow.getChildAt(0) as TextView
                val count = titleRow.getChildAt(1) as TextView
                val scaled = activity.resources.displayMetrics.scaledDensity
                assertTrue("Inventory name must be at least 18sp", title.textSize / scaled >= 17.9f)
                assertTrue(title.textSize >= count.textSize * 1.5f)
                assertTrue(count.textSize / scaled <= 11.1f)
                assertTrue(selected.minimumHeight >= (48 * activity.resources.displayMetrics.density).toInt())
                assertTrue("Selection changes background", selected.background.isStateful)
            }
        } finally {
            i.runOnMainSync { activity.finish() }
        }
    }
}
