package com.example.cardmanager.ui

import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.MainActivity
import com.example.cardmanager.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ImportCompactLayoutTest {
    @Test fun editorStaysFiveLinesAndSummaryStaysImmediatelyBelowIt() {
        val i = InstrumentationRegistry.getInstrumentation()
        val activity = i.startActivitySync(Intent(i.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        try {
            i.runOnMainSync {
                val root = LayoutInflater.from(activity).inflate(R.layout.dialog_import, null)
                val input = root.findViewById<EditText>(R.id.input)
                val counter = root.findViewById<TextView>(R.id.counter)
                val expiry = root.findViewById<View>(R.id.expiry)
                val body = generateSequence(input.parent) { it.parent }
                    .filterIsInstance<NestedScrollView>().first()
                counter.text = "共 1 条 · 新增 1 条 · 重复 0 条"
                fun measure(height: Int) {
                    root.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
                    root.layout(0, 0, 360, height)
                }
                measure(1600)
                assertEquals(5, input.minLines)
                assertEquals(5, input.maxLines)
                assertFalse("Body must not stretch the editor to the viewport", body.isFillViewport)
                val compactHeight = input.height
                assertTrue("Editor height must remain close to five lines",
                    compactHeight <= input.lineHeight * 6 + input.paddingTop + input.paddingBottom)
                assertEquals(input.parent, counter.parent)
                assertEquals("Summary must directly follow the editor", input.bottom, counter.top)
                input.setText((1..100).joinToString("\n") { "卡密-$it" })
                measure(1600)
                // CJK fallback font metrics may be slightly taller than the empty hint.
                // The editor must remain five lines, not grow with all 100 input lines.
                assertTrue("Pasted data must scroll inside the bounded editor",
                    input.height <= compactHeight + input.lineHeight)
                val filledHeight = input.height
                assertTrue(input.canScrollVertically(1))
                measure(500)
                assertEquals("Keyboard resize must not enlarge the editor", filledHeight, input.height)
                assertTrue(expiry.bottom <= body.top)
                assertTrue(expiry.bottom < root.height)
            }
        } finally {
            i.runOnMainSync { activity.finish() }
        }
    }
}
