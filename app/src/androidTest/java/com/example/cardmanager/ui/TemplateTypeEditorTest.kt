package com.example.cardmanager.ui

import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import android.content.ClipboardManager
import android.content.ClipData
import android.os.Parcel
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.MainActivity
import com.example.cardmanager.R
import com.example.cardmanager.util.Defaults
import com.example.cardmanager.util.TemplatePolicy
import com.google.android.material.materialswitch.MaterialSwitch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Exercises the type editor through the same controls as the settings page. */
@RunWith(AndroidJUnit4::class)
class TemplateTypeEditorTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    private fun descendants(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()

    private fun clickText(text: String) {
        repeat(50) {
            val nodes = instrumentation.uiAutomation.rootInActiveWindow?.findAccessibilityNodeInfosByText(text).orEmpty()
            val node = nodes.firstOrNull { it.text?.toString() == text && it.isClickable }
            if (node != null) {
                assertTrue("Click $text", node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
                instrumentation.waitForIdleSync()
                return
            }
            Thread.sleep(100)
        }
        throw AssertionError("No clickable text: $text")
    }

    private fun awaitUi(scenario: ActivityScenario<MainActivity>, assertion: (MainActivity) -> Unit) {
        var error: AssertionError? = null
        repeat(50) {
            scenario.onActivity { activity ->
                try { assertion(activity); error = null } catch (e: AssertionError) { error = e }
            }
            if (error == null) return
            Thread.sleep(100)
        }
        throw error!!
    }

    private fun page(activity: MainActivity) = activity.supportFragmentManager.findFragmentByTag("tab_template") as TemplateFragment

    private fun bodyEditor(activity: MainActivity) = page(activity).childFragmentManager
        .findFragmentByTag("template-body-editor") as TemplateBodyEditorDialog

    @Test fun friendlyLabelsKeepCanonicalTokensThroughClipboardAndParcelRestore() {
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        val clipboard = instrumentation.targetContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager
        var previousClip: ClipData? = null
        val raw = "自定义 【本次卡密】\n实际 {card_code}\n{tutorial_link}\n{disclaimer}\n{date}"
        var result: String? = null
        try {
            scenario.onActivity { activity ->
                previousClip = clipboard.primaryClip
                activity.supportFragmentManager.setFragmentResultListener(TemplateBodyEditorDialog.RESULT, activity) { _, bundle ->
                    result = bundle.getString("content")
                }
                TemplateBodyEditorDialog.newInstance(raw, "clipboard-test").showNow(activity.supportFragmentManager, "clipboard-editor")
            }
            scenario.onActivity { activity ->
                val dialog = activity.supportFragmentManager.findFragmentByTag("clipboard-editor") as TemplateBodyEditorDialog
                val editor = dialog.requireView().findViewById<EditText>(R.id.bodyEditorInput)
                assertEquals(raw, TemplateTokenText.storage(editor.text))
                assertFalse("The UI must not expose storage markers", editor.text.toString().contains("{card_code}"))
                editor.requestFocus()
                editor.setSelection(0, editor.length())
                assertTrue(editor.onTextContextMenuItem(android.R.id.copy))
                assertEquals(raw, clipboard.primaryClip!!.getItemAt(0).coerceToText(activity).toString())
                assertTrue(editor.onTextContextMenuItem(android.R.id.cut))
                assertEquals("", editor.text.toString())
                assertEquals(raw, clipboard.primaryClip!!.getItemAt(0).coerceToText(activity).toString())
                assertTrue(editor.onTextContextMenuItem(android.R.id.paste))
                assertEquals(raw, TemplateTokenText.storage(editor.text))
                assertFalse(editor.text.toString().contains("{card_code}"))
                val cursor = editor.length()
                editor.setSelection(cursor)

                // Force an actual Parcel round trip: non-Parcelable token metadata cannot
                // accidentally survive as an in-memory reference as it can on recreation.
                val originalState = activity.supportFragmentManager.saveFragmentInstanceState(dialog)!!
                val parcel = Parcel.obtain()
                val state = try {
                    originalState.writeToParcel(parcel, 0)
                    parcel.setDataPosition(0)
                    androidx.fragment.app.Fragment.SavedState.CREATOR.createFromParcel(parcel)
                } finally { parcel.recycle() }
                dialog.dismissNow()
                val restored = TemplateBodyEditorDialog.newInstance(raw, "clipboard-test")
                restored.setInitialSavedState(state)
                restored.showNow(activity.supportFragmentManager, "clipboard-editor")
                val restoredEditor = restored.requireView().findViewById<EditText>(R.id.bodyEditorInput)
                assertEquals(raw, TemplateTokenText.storage(restoredEditor.text))
                assertFalse(restoredEditor.text.toString().contains("{card_code}"))
                assertEquals(cursor, restoredEditor.selectionStart)
                restored.requireView().findViewById<View>(R.id.bodyEditorDone).performClick()
            }
            assertEquals(raw, result)
        } finally {
            scenario.onActivity { clipboard.setPrimaryClip(previousClip ?: ClipData.newPlainText("", "")) }
            scenario.close()
        }
    }

    @Test fun keyboardDoesNotCoverPerTypeLinkOrDisclaimerWhileEditing() = runBlocking {
        val repo = (instrumentation.targetContext.applicationContext as CardManagerApp).repository
        repo.ensureDefaultTypes()
        val backup = repo.exportBackup()
        try {
            repo.saveTemplateSettings(repo.rawTemplate("A")!!.copy(
                content = "独立文案 {card_code}\n第一段说明\n第二段说明\n第三段说明\n{tutorial_link}\n{disclaimer}",
                tutorialUrl = "https://own.example", disclaimer = "独立声明", inheritContent = false,
                inheritTutorial = false, inheritDisclaimer = false))
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                scenario.onActivity { it.openTemplate("A") }
                awaitUi(scenario) { assertNotNull(it.findViewById<View>(R.id.templateBodySample)) }
                for (title in listOf("教程链接", "免责声明")) {
                    scenario.onActivity { activity ->
                        val input = descendants(page(activity).requireView()).filterIsInstance<EditText>()
                            .single { it.contentDescription == title }
                        input.requestFocus()
                        input.requestRectangleOnScreen(android.graphics.Rect(0, 0, input.width, input.height), true)
                        (activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                            .showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
                    }
                    awaitUi(scenario) { activity ->
                        val root = page(activity).requireView()
                        val input = descendants(root).filterIsInstance<EditText>().single { it.contentDescription == title }
                        val insets = ViewCompat.getRootWindowInsets(root)!!
                        assertTrue("Software keyboard must be visible", insets.isVisible(WindowInsetsCompat.Type.ime()))
                        assertTrue("$title keeps input focus", input.hasFocus())
                        val inputLocation = IntArray(2).also { input.getLocationOnScreen(it) }
                        val windowLocation = IntArray(2).also { activity.window.decorView.getLocationOnScreen(it) }
                        val keyboardTop = windowLocation[1] + activity.window.decorView.height - insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                        assertTrue("$title is covered by keyboard: bottom=${inputLocation[1] + input.height}, keyboardTop=$keyboardTop",
                            inputLocation[1] + input.height <= keyboardTop)
                    }
                    scenario.onActivity { activity ->
                        val input = descendants(page(activity).requireView()).filterIsInstance<EditText>()
                            .single { it.contentDescription == title }
                        input.setSelection(input.length())
                        input.text.append("修改")
                    }
                    awaitUi(scenario) { activity ->
                        val root = page(activity).requireView()
                        val input = descendants(root).filterIsInstance<EditText>().single { it.contentDescription == title }
                        assertTrue(input.hasFocus())
                        assertTrue(input.text.endsWith("修改"))
                        assertEquals(input.length(), input.selectionStart)
                        assertTrue("Editing must not reset scroll to the top", activity.findViewById<androidx.core.widget.NestedScrollView>(R.id.editorScroll).scrollY > 0)
                    }
                }
            } finally { scenario.close() }
        } finally { repo.restoreBackup(backup, true) }
    }

    @Test fun cancelBodyChangesAndFollowingRoundTripPreserveIndependentOverrides() = runBlocking {
        val repo = (instrumentation.targetContext.applicationContext as CardManagerApp).repository
        repo.ensureDefaultTypes()
        val backup = repo.exportBackup()
        try {
            repo.saveTemplateSettings(Defaults.template(TemplatePolicy.SHARED, "通用").copy(content = "通用 {card_code}"))
            repo.saveTemplateSettings(repo.rawTemplate("A")!!.copy(content = "独立原文 {card_code}",
                tutorialUrl = "https://own.example", disclaimer = "独立声明", inheritContent = false,
                inheritTutorial = false, inheritDisclaimer = false))
            val savedType = repo.rawTemplate("A")!!
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            try {
                scenario.onActivity { it.findViewById<View>(R.id.nav_template).performClick() }
                clickText("编辑通用模板")
                awaitUi(scenario) { assertNotNull(it.findViewById<View>(R.id.templateBodyEdit)) }
                scenario.onActivity { activity ->
                    activity.findViewById<com.google.android.material.tabs.TabLayout>(R.id.templateTabs).getTabAt(1)!!.select()
                }
                awaitUi(scenario) { activity ->
                    assertTrue(descendants(page(activity).requireView()).any { it.contentDescription?.toString()?.endsWith("，编辑") == true })
                }
                scenario.onActivity { activity -> page(activity).switchType("A") }
                awaitUi(scenario) { assertEquals("独立原文 ABCD-1234-EFGH", it.findViewById<TextView>(R.id.templateBodySample)?.text?.toString()) }
                scenario.onActivity { it.findViewById<View>(R.id.templateBodyEdit).performClick() }
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    bodyEditor(activity).requireView().apply {
                        findViewById<EditText>(R.id.bodyEditorInput).setText(TemplateTokenText.display("应放弃 {card_code}"))
                        findViewById<View>(R.id.bodyEditorCancel).performClick()
                    }
                }
                clickText("放弃修改")
                awaitUi(scenario) { activity ->
                    assertEquals("独立原文 ABCD-1234-EFGH", activity.findViewById<TextView>(R.id.templateBodySample)?.text?.toString())
                    assertFalse(activity.findViewById<View>(R.id.btnSave).isEnabled)
                }
                scenario.onActivity { activity ->
                    descendants(page(activity).requireView()).filterIsInstance<TextView>().single { it.text.toString() == "恢复跟随通用" }.performClick()
                }
                clickText("跟随通用")
                awaitUi(scenario) { assertEquals("通用 ABCD-1234-EFGH", it.findViewById<TextView>(R.id.templateBodySample)?.text?.toString()) }
                scenario.onActivity { it.findViewById<View>(R.id.btnSave).performClick() }
                clickText("确认保存")
                awaitUi(scenario) { assertFalse(it.findViewById<View>(R.id.btnSave).isEnabled) }
                assertEquals(savedType.content, repo.rawTemplate("A")!!.content)
                assertTrue(repo.rawTemplate("A")!!.inheritContent)
                scenario.recreate()
                awaitUi(scenario) { assertEquals("通用 ABCD-1234-EFGH", it.findViewById<TextView>(R.id.templateBodySample)?.text?.toString()) }
                scenario.onActivity { activity ->
                    descendants(page(activity).requireView()).filterIsInstance<TextView>().single { it.text.toString() == "改为单独设置" }.performClick()
                }
                clickText("单独设置")
                awaitUi(scenario) { assertEquals("独立原文 ABCD-1234-EFGH", it.findViewById<TextView>(R.id.templateBodySample)?.text?.toString()) }
            } finally { scenario.close() }
        } finally { repo.restoreBackup(backup, true) }
    }

    @Test fun typeDraftAndBodyEditorSurviveRecreationAndSaveOnlyTheirOwnScope() = runBlocking {
        val repo = (instrumentation.targetContext.applicationContext as CardManagerApp).repository
        repo.ensureDefaultTypes()
        val backup = repo.exportBackup()
        try {
            repo.saveTemplateSettings(Defaults.template(TemplatePolicy.SHARED, "通用").copy(
                content = "通用 {card_code}\n{tutorial_link}\n{disclaimer}", tutorialUrl = "https://shared.example", disclaimer = "通用声明"))
            val originalShared = repo.rawTemplate(TemplatePolicy.SHARED)!!
            val originalType = repo.rawTemplate("A")!!.copy(content = "暂存正文 {card_code}",
                tutorialUrl = "https://own.example", disclaimer = "暂存声明", inheritContent = true,
                inheritTutorial = true, inheritDisclaimer = true)
            repo.saveTemplateSettings(originalType)
            val scenario = ActivityScenario.launch(MainActivity::class.java)
            var visibleCursor = 0
            try {
                scenario.onActivity { it.openTemplate("A") }
                awaitUi(scenario) { assertEquals("通用 ABCD-1234-EFGH\nhttps://shared.example\n通用声明",
                    it.findViewById<TextView>(R.id.templateBodySample)?.text?.toString()) }
                scenario.onActivity { activity ->
                    descendants(page(activity).requireView()).filterIsInstance<TextView>().single { it.text.toString() == "改为单独设置" }.performClick()
                }
                clickText("单独设置")
                scenario.onActivity { activity ->
                    val views = descendants(page(activity).requireView())
                    views.filterIsInstance<MaterialSwitch>().forEach { it.isChecked = true }
                    views.filterIsInstance<EditText>().single { it.contentDescription == "教程链接" }.setText("https://draft.example")
                    views.filterIsInstance<EditText>().single { it.contentDescription == "免责声明" }.setText("草稿声明")
                    activity.findViewById<View>(R.id.templateBodyEdit).performClick()
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    bodyEditor(activity).requireView().findViewById<EditText>(R.id.bodyEditorInput).apply {
                        assertEquals("暂存正文 {card_code}", TemplateTokenText.storage(text))
                        setText(TemplateTokenText.display("独立草稿 {card_code}\n{tutorial_link}\n{disclaimer}"))
                        visibleCursor = length()
                        setSelection(visibleCursor)
                    }
                }
                scenario.recreate()
                scenario.onActivity { activity ->
                    val dialog = bodyEditor(activity)
                    val input = dialog.requireView().findViewById<EditText>(R.id.bodyEditorInput)
                    assertEquals("独立草稿 {card_code}\n{tutorial_link}\n{disclaimer}", TemplateTokenText.storage(input.text))
                    assertEquals(visibleCursor, input.selectionStart)
                    dialog.requireView().findViewById<View>(R.id.bodyEditorDone).performClick()
                }
                awaitUi(scenario) { activity ->
                    assertEquals("独立草稿 ABCD-1234-EFGH\nhttps://draft.example\n草稿声明",
                        activity.findViewById<TextView>(R.id.templateBodySample)?.text?.toString())
                    assertTrue(activity.findViewById<View>(R.id.btnSave).isEnabled)
                }
                assertEquals(originalShared, repo.rawTemplate(TemplatePolicy.SHARED))
                assertTrue(repo.rawTemplate("A")!!.inheritContent)
                scenario.onActivity { it.findViewById<View>(R.id.btnSave).performClick() }
                clickText("确认保存")
                awaitUi(scenario) { assertFalse(it.findViewById<View>(R.id.btnSave).isEnabled) }
                scenario.onActivity { activity ->
                    page(activity).switchType("B")
                    page(activity).switchType("A")
                }
                awaitUi(scenario) { assertEquals("独立草稿 ABCD-1234-EFGH\nhttps://draft.example\n草稿声明",
                    it.findViewById<TextView>(R.id.templateBodySample)?.text?.toString()) }
                val saved = repo.rawTemplate("A")!!
                assertFalse(saved.inheritContent || saved.inheritTutorial || saved.inheritDisclaimer)
                assertEquals("独立草稿 {card_code}\n{tutorial_link}\n{disclaimer}", saved.content)
                assertEquals(originalShared, repo.rawTemplate(TemplatePolicy.SHARED))
            } finally { scenario.close() }
        } finally { repo.restoreBackup(backup, true) }
    }
}
