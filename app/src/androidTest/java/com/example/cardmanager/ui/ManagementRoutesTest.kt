package com.example.cardmanager.ui

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.MainActivity
import com.example.cardmanager.R
import com.google.android.material.bottomnavigation.BottomNavigationView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ManagementRoutesTest {
    private fun nodes(view: View): List<View> = listOf(view) + if (view is ViewGroup)
        (0 until view.childCount).flatMap { nodes(view.getChildAt(it)) } else emptyList()

    @Test fun managementHomeHasExplicitRoutesAndTemplateBackReturnsHome() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.nav_template }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            // Repository state arrives asynchronously; wait for the actual home controls.
            var ready = false
            repeat(50) {
                scenario.onActivity { activity ->
                    val page = activity.supportFragmentManager.findFragmentByTag("tab_template") as? TemplateFragment
                    ready = page?.view?.let { root -> nodes(root).any { it is TextView && it.text == "编辑通用模板" } } == true
                }
                if (!ready) Thread.sleep(100)
            }
            assertTrue(ready)
            scenario.onActivity { activity ->
                val page = activity.supportFragmentManager.findFragmentByTag("tab_template") as TemplateFragment
                val views = nodes(page.requireView())
                // 第二版视觉：管理首页 = 深色 hero（使用中徽章）+ 类型卡 + 虚线新建卡
                assertTrue("管理首页应有使用中徽章", views.any { it is TextView && it.text == "使用中" })
                assertTrue("管理首页应有虚线新建入口", views.any { it is TextView && it.text == "＋ 为类型单独设置" })
                views.first { it is TextView && it.text == "编辑通用模板" }.performClick()
                assertTrue(page.handleBack())
                assertFalse(page.handleBack())
                assertTrue(nodes(page.requireView()).any { it is TextView && it.text == "编辑通用模板" })
            }
        }
    }
}
