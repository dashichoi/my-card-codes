package com.example.cardmanager.ui

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PendingBannerLayoutTest {
    @Test fun bannerUsesLivePendingTasksAndContinueOpensExistingTaskPicker() = kotlinx.coroutines.runBlocking<Unit> {
        val i = InstrumentationRegistry.getInstrumentation()
        val app = i.targetContext.applicationContext as com.example.cardmanager.CardManagerApp
        val repo = app.repository
        val original = repo.exportBackup()
        var activity: com.example.cardmanager.MainActivity? = null
        try {
            val a = repo.addType("待办验证一")
            val b = repo.addType("待办验证二")
            repo.importCodes(a.key, "QA-BANNER-ONE")
            repo.importCodes(b.key, "QA-BANNER-TWO")
            repo.deliver(a.key)
            repo.deliver(b.key)
            activity = i.startActivitySync(android.content.Intent(i.targetContext, com.example.cardmanager.MainActivity::class.java)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) as com.example.cardmanager.MainActivity
            // 历史记录已降级为「我的 → 数据」的二级页：先切到我的，等页面渲染后再点入口
            i.runOnMainSync { activity!!.findViewById<View>(R.id.nav_me).performClick() }
            var meReady = false
            for (attempt in 0 until 50) {
                i.runOnMainSync { meReady = activity!!.findViewById<View>(R.id.rowHistory) != null }
                if (meReady) break
                Thread.sleep(100)
            }
            assertTrue("我的页应渲染出历史记录入口", meReady)
            i.runOnMainSync { activity!!.findViewById<View>(R.id.rowHistory).performClick() }
            Thread.sleep(600)
            var ready = false
            for (attempt in 0 until 60) {
                i.runOnMainSync {
                    ready = activity!!.findViewById<TextView>(R.id.pendingSummary)?.text?.contains("待办验证二") == true
                }
                if (ready) break
                Thread.sleep(100)
            }
            assertTrue("Pending summaries must reflect repository tasks", ready)
            i.runOnMainSync {
                val root = activity!!.findViewById<View>(R.id.pendingBanner)
                assertEquals(View.VISIBLE, root.visibility)
                activity!!.findViewById<View>(R.id.btnContinuePending).performClick()
            }
            i.waitForIdleSync()
            var window: android.view.accessibility.AccessibilityNodeInfo? = null
            for (attempt in 0 until 50) {
                window = i.uiAutomation.rootInActiveWindow
                if (window?.findAccessibilityNodeInfosByText("选择待确认任务")?.isNotEmpty() == true) break
                Thread.sleep(100)
            }
            assertNotNull("Pending picker window must appear", window)
            assertTrue(window!!.findAccessibilityNodeInfosByText("选择待确认任务").isNotEmpty())
            assertTrue(window!!.findAccessibilityNodeInfosByText("QA-BANNER-ONE").isNotEmpty())
            assertTrue(window!!.findAccessibilityNodeInfosByText("QA-BANNER-TWO").isNotEmpty())
            i.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            i.waitForIdleSync()
            i.uiAutomation.takeScreenshot()?.let { bitmap ->
                java.io.FileOutputStream(java.io.File(i.targetContext.getExternalFilesDir(null), "qa-pending-banner.png")).use {
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
                bitmap.recycle()
            }
        } finally {
            i.runOnMainSync { activity?.finish() }
            repo.restoreBackup(original, true)
        }
    }

    @Test fun continueActionIsOnRightOfSummaryAtSmallPhoneWidths() {
        val i=InstrumentationRegistry.getInstrumentation()
        i.runOnMainSync {
            val context: Context=ContextThemeWrapper(i.targetContext,R.style.Theme_CardManager)
            val root=LayoutInflater.from(context).inflate(R.layout.fragment_history,null)
            fun id(name:String)=context.resources.getIdentifier(name,"id",context.packageName)
            val banner=root.findViewById<View>(id("pendingBanner"))
            assertNotNull("History needs real pending summary",banner)
            val text=root.findViewById<TextView>(id("pendingSummary"))
            val button=root.findViewById<View>(id("btnContinuePending"))
            banner!!.visibility=View.VISIBLE
            text.text="2 条发货待确认\n年度会员 1 条，体验卡 1 条"
            for(w in listOf(320,400)) {
                val width=(w*context.resources.displayMetrics.density).toInt()
                root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1800,View.MeasureSpec.EXACTLY))
                root.layout(0,0,width,root.measuredHeight)
                assertTrue("Continue must sit to the right",button.left>=text.right)
                assertTrue(button.height>=48*context.resources.displayMetrics.density-1)
                assertTrue(button.bottom<=banner.height)
            }
        }
    }
}
