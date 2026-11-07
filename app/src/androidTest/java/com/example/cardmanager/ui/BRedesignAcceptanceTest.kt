package com.example.cardmanager.ui

import android.view.View
import androidx.appcompat.app.AppCompatDelegate
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.MainActivity
import com.example.cardmanager.R
import com.google.android.material.bottomnavigation.BottomNavigationView
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Emulator-only fixture; finally restores the database and preferences. Never run on a user's phone. */
@RunWith(AndroidJUnit4::class)
class BRedesignAcceptanceTest {
    private fun awaitText(text: String): android.view.accessibility.AccessibilityNodeInfo {
        val i=InstrumentationRegistry.getInstrumentation()
        repeat(60) {
            i.uiAutomation.rootInActiveWindow?.findAccessibilityNodeInfosByText(text)
                ?.firstOrNull { it.text?.toString() == text }?.let { return it }
            Thread.sleep(100)
        }
        throw AssertionError("Visible UI text did not appear: $text")
    }
    private fun clickText(text: String) {
        var node=awaitText(text)
        while (!node.isClickable && node.parent != null) node=node.parent
        assertTrue(node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }
    @Test fun fivePagesLightDarkAndRecreationRemainUsable() = runBlocking<Unit> {
        val i=InstrumentationRegistry.getInstrumentation()
        check(android.os.Build.MODEL.contains("sdk", true)) { "Acceptance fixtures are emulator-only" }
        val app=i.targetContext.applicationContext as CardManagerApp
        val repo=app.repository
        repo.ensureDefaultTypes()
        val backup=repo.exportBackup()
        val oldType=app.prefs.selectedType
        val oldMode=AppCompatDelegate.getDefaultNightMode()
        try {
            val month=repo.addType("月度会员")
            val year=repo.addType("年度会员")
            repo.importCodes(month.key,(1..18).joinToString("\n") { "QA-B20-MONTH-${it.toString().padStart(2,'0')}" },System.currentTimeMillis()+86_400_000)
            repo.importCodes(year.key,(1..8).joinToString("\n") { "QA-B20-YEAR-$it" })
            repo.deliver(year.key)
            val pinned=repo.saveQuickSnippet(null,"售后回复","使用中遇到问题，请发送截图，\n我会帮你核对。")
            repo.setQuickSnippetPinned(pinned,true)
            val image=android.graphics.Bitmap.createBitmap(120,80,android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(38,98,73)) }
            val bytes=java.io.ByteArrayOutputStream().apply { image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,this) }.toByteArray()
            image.recycle()
            val imageName=app.imageStore.importStream(bytes.inputStream(),true)
            try { repo.saveQuickSnippet(null,"兑换教程","打开兑换页面，粘贴卡密后确认。",org.json.JSONArray(listOf(imageName)).toString()) }
            finally { app.imageStore.unpin(listOf(imageName)) }
            repo.saveTemplate(month.key,"月度会员模板","卡密：{card_code}\n使用方法：{tutorial_link}\n\n{disclaimer}","example.com/tutorial","请核对类型后兑换，卡密请妥善保管。")
            app.prefs.selectedType=month.key
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                for ((theme,mode) in listOf("light" to AppCompatDelegate.MODE_NIGHT_NO,"dark" to AppCompatDelegate.MODE_NIGHT_YES)) {
                    i.runOnMainSync { AppCompatDelegate.setDefaultNightMode(mode) }
                    i.waitForIdleSync()
                    for ((name,id) in listOf("delivery" to R.id.nav_deliver,"inventory" to R.id.nav_inventory,
                        "quick" to R.id.nav_quick,"me" to R.id.nav_me,"management" to R.id.nav_template)) {
                        scenario.onActivity { it.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId=id }
                        i.waitForIdleSync()
                        Thread.sleep(600) // Wait for layout, repository emissions and native transitions before capture.
                        scenario.onActivity {
                            assertEquals(id,it.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId)
                            assertTrue(it.findViewById<View>(R.id.bottomNav).isShown)
                            if (id == R.id.nav_inventory) {
                                val tag = "tab_inventory"
                                val list = it.supportFragmentManager.findFragmentByTag(tag)!!.requireView().findViewById<View>(R.id.list)
                                val landscape = it.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                                val minimumDp = if (landscape) 64 else 100
                                assertTrue("$name must retain meaningful list space, not only navigation",
                                    list.height >= minimumDp * it.resources.displayMetrics.density)
                            }
                        }
                        i.uiAutomation.takeScreenshot()?.let { bitmap ->
                            java.io.FileOutputStream(java.io.File(i.targetContext.getExternalFilesDir(null),"b20-$theme-$name.png")).use {
                                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)
                            }
                            bitmap.recycle()
                        }
                        if (theme == "light" && id == R.id.nav_inventory) {
                            scenario.onActivity {
                                val list=it.supportFragmentManager.findFragmentByTag("tab_inventory")!!.requireView()
                                    .findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.list)
                                assertNotNull(list.getChildAt(0))
                                list.getChildAt(0).performClick()
                            }
                            clickText("更多操作")
                            awaitText("用这张发货")
                            awaitText("设置有效期")
                            i.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                            i.waitForIdleSync()
                        }
                        if (theme == "light" && id == R.id.nav_me) {
                            // 历史记录已改为「我的 → 数据」下的二级页
                            scenario.onActivity { it.findViewById<View>(R.id.rowHistory).performClick() }
                            i.waitForIdleSync()
                            Thread.sleep(500)
                            scenario.onActivity {
                                val page = it.supportFragmentManager.findFragmentByTag("history_page")
                                assertNotNull("History must open from 我的", page)
                                assertTrue(page!!.requireView().findViewById<View>(R.id.list).height > 0)
                            }
                            var compact=false
                            scenario.onActivity {
                                val root=it.supportFragmentManager.findFragmentByTag("history_page")!!.requireView()
                                val button=root.findViewById<View>(R.id.compactFilters)
                                compact=button.isShown
                                if (compact) button.performClick()
                            }
                            if (compact) {
                                var edit: android.view.accessibility.AccessibilityNodeInfo?=null
                                repeat(50) {
                                    edit=i.uiAutomation.rootInActiveWindow?.findAccessibilityNodeInfosByText("搜索卡密、类型或文案")
                                        ?.firstOrNull { it.className == "android.widget.EditText" }
                                    if (edit == null) Thread.sleep(100)
                                }
                                assertNotNull(edit)
                                assertTrue(edit!!.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT,
                                    android.os.Bundle().apply { putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,"QA-B20") }))
                                clickText("查看记录")
                                scenario.recreate()
                                i.waitForIdleSync()
                                Thread.sleep(400)
                                scenario.onActivity {
                                    val input=it.supportFragmentManager.findFragmentByTag("history_page")!!.requireView()
                                        .findViewById<android.widget.EditText>(R.id.searchInput)
                                    assertEquals("Compact search survives recreation", "QA-B20", input.text.toString())
                                    input.setText("")
                                    it.supportFragmentManager.popBackStackImmediate()
                                }
                            } else {
                                scenario.onActivity { it.supportFragmentManager.popBackStackImmediate() }
                            }
                            i.waitForIdleSync()
                        }
                    }
                }
                scenario.recreate()
                i.waitForIdleSync()
                scenario.onActivity { assertNotNull(it.supportFragmentManager.findFragmentByTag("tab_template")) }
            }
        } finally {
            i.runOnMainSync { AppCompatDelegate.setDefaultNightMode(oldMode) }
            repo.restoreBackup(backup,true)
            app.prefs.selectedType=oldType
        }
    }
}
