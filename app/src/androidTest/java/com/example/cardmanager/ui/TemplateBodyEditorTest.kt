package com.example.cardmanager.ui

import android.content.Intent
import android.widget.EditText
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.MainActivity
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.util.Defaults
import com.example.cardmanager.util.TemplatePolicy
import com.example.cardmanager.R
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TemplateBodyEditorTest {
    private fun windowWithText(text: String): AccessibilityNodeInfo {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        repeat(50) {
            val root = automation.rootInActiveWindow
            if (root != null && root.findAccessibilityNodeInfosByText(text).isNotEmpty()) return root
            Thread.sleep(100)
        }
        throw AssertionError("Window did not show: $text")
    }
    @Test fun overviewIsReadOnlyAndCompletionDoesNotSaveTheTemplate() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val repo = (instrumentation.targetContext.applicationContext as CardManagerApp).repository
        repo.ensureDefaultTypes()
        val backup = repo.exportBackup()
        repo.saveTemplateSettings(Defaults.template(TemplatePolicy.SHARED, "通用").copy(content = "示例 {card_code}"))
        val saved = repo.rawTemplate(TemplatePolicy.SHARED)!!
        val activity = instrumentation.startActivitySync(Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        try {
            instrumentation.runOnMainSync { activity.findViewById<View>(R.id.nav_template).performClick() }
            val home = windowWithText("编辑通用模板")
            assertTrue(home.findAccessibilityNodeInfosByText("编辑通用模板").first { it.isClickable }
                .performAction(AccessibilityNodeInfo.ACTION_CLICK))
            windowWithText("编辑文案")
            instrumentation.runOnMainSync {
                val sample = activity.findViewById<android.widget.TextView>(R.id.templateBodySample)
                assertFalse(sample is EditText)
                assertFalse(sample.isFocusable || sample.isClickable || sample.isLongClickable)
                assertEquals("示例 ABCD-1234-EFGH", sample.text.toString())
                val save = activity.findViewById<View>(R.id.btnSave)
                assertFalse("Unchanged templates must not offer an active save action", save.isEnabled)
                val savePosition = IntArray(2)
                val tabsPosition = IntArray(2)
                save.getLocationOnScreen(savePosition)
                activity.findViewById<View>(R.id.templateTabs).getLocationOnScreen(tabsPosition)
                assertTrue("Save belongs in the header, above template tabs", savePosition[1] < tabsPosition[1])
                activity.findViewById<View>(R.id.templateBodyEdit).performClick()
            }
            windowWithText("完成编辑")
            instrumentation.runOnMainSync {
                val fragment = activity.supportFragmentManager.findFragmentByTag("tab_template")!!
                val dialog = fragment.childFragmentManager.findFragmentByTag("template-body-editor") as TemplateBodyEditorDialog
                dialog.requireView().findViewById<EditText>(R.id.bodyEditorInput).setText("新草稿 {card_code}")
                dialog.requireView().findViewById<View>(R.id.bodyEditorDone).performClick()
            }
            windowWithText("新草稿 ABCD-1234-EFGH")
            instrumentation.runOnMainSync { assertTrue(activity.findViewById<View>(R.id.btnSave).isEnabled) }
            assertEquals(saved, repo.rawTemplate(TemplatePolicy.SHARED))
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
            repo.restoreBackup(backup, true)
        }
    }
    @Test fun completeReturnsDraftOnlyAndCancelDoesNotReturnChanges() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val activity = instrumentation.startActivitySync(Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        var result: String? = null
        instrumentation.runOnMainSync {
            activity.supportFragmentManager.setFragmentResultListener(TemplateBodyEditorDialog.RESULT, activity) { _, bundle ->
                result = bundle.getString("content")
            }
            TemplateBodyEditorDialog.newInstance("原文 {card_code}", "test").showNow(activity.supportFragmentManager, "body-editor")
        }
        instrumentation.waitForIdleSync()
        instrumentation.runOnMainSync {
            val editor = activity.supportFragmentManager.findFragmentByTag("body-editor") as TemplateBodyEditorDialog
            val root = editor.requireView()
            root.findViewById<EditText>(R.id.bodyEditorInput).setText("新文案 {card_code}")
            assertNull(result)
            root.findViewById<android.view.View>(R.id.bodyEditorDone).performClick()
        }
        instrumentation.waitForIdleSync()
        assertEquals("新文案 {card_code}", result)
        result = null
        instrumentation.runOnMainSync {
            TemplateBodyEditorDialog.newInstance("保留 {card_code}", "test").showNow(activity.supportFragmentManager, "body-editor")
        }
        instrumentation.waitForIdleSync()
        instrumentation.runOnMainSync {
            val editor = activity.supportFragmentManager.findFragmentByTag("body-editor") as TemplateBodyEditorDialog
            editor.requireView().findViewById<EditText>(R.id.bodyEditorInput).setText("不应保存的修改")
            editor.requireView().findViewById<View>(R.id.bodyEditorCancel).performClick()
        }
        instrumentation.waitForIdleSync()
        assertNull(result)
        val discard = windowWithText("放弃修改").findAccessibilityNodeInfosByText("放弃修改").first()
        discard.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        instrumentation.waitForIdleSync()
        assertNull(result)
        instrumentation.runOnMainSync {
            assertNull(activity.supportFragmentManager.findFragmentByTag("body-editor"))
        }
        instrumentation.runOnMainSync { activity.finish() }
    }

    @Test fun automaticContentPickerExplainsAndReplacesTheSelectedText() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val activity = instrumentation.startActivitySync(Intent(instrumentation.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        instrumentation.runOnMainSync {
            TemplateBodyEditorDialog.newInstance("前替换后 {card_code}", "test").showNow(activity.supportFragmentManager, "body-editor")
        }
        instrumentation.waitForIdleSync()
        instrumentation.runOnMainSync {
            val editor = activity.supportFragmentManager.findFragmentByTag("body-editor") as TemplateBodyEditorDialog
            editor.requireView().findViewById<EditText>(R.id.bodyEditorInput).setSelection(1, 3)
            editor.requireView().findViewById<View>(R.id.bodyEditorInsert).performClick()
        }
        instrumentation.waitForIdleSync()
        val root = windowWithText("使用模板页的教程链接")
        assertTrue(root.findAccessibilityNodeInfosByText("使用模板页的教程链接").isNotEmpty())
        val title = root.findAccessibilityNodeInfosByText("教程链接").first { it.text?.toString() == "教程链接" }
        // ListView handles item touches; its child labels need not expose ACTION_CLICK.
        val bounds = android.graphics.Rect()
        title.getBoundsInScreen(bounds)
        val now = android.os.SystemClock.uptimeMillis()
        instrumentation.sendPointerSync(android.view.MotionEvent.obtain(now, now, android.view.MotionEvent.ACTION_DOWN,
            bounds.centerX().toFloat(), bounds.centerY().toFloat(), 0))
        instrumentation.sendPointerSync(android.view.MotionEvent.obtain(now, now + 30, android.view.MotionEvent.ACTION_UP,
            bounds.centerX().toFloat(), bounds.centerY().toFloat(), 0))
        instrumentation.waitForIdleSync()
        instrumentation.runOnMainSync {
            val editor = activity.supportFragmentManager.findFragmentByTag("body-editor") as TemplateBodyEditorDialog
            val input = editor.requireView().findViewById<EditText>(R.id.bodyEditorInput)
            assertEquals("前{tutorial_link}后 {card_code}", TemplateTokenText.storage(input.text))
            assertEquals(1 + "【教程链接】".length, input.selectionStart)
            editor.dismissNow(); activity.finish()
        }
    }
}
