package com.example.cardmanager.ui

import android.content.Intent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.MainActivity
import com.example.cardmanager.R
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InventoryBulkUiTest {
    private fun window(text: String): AccessibilityNodeInfo {
        repeat(60) {
            val root = InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow
            if (root != null && root.findAccessibilityNodeInfosByText(text).isNotEmpty()) return root
            Thread.sleep(100)
        }
        throw AssertionError("Missing UI: $text")
    }
    private fun click(text: String) {
        val node = window(text).findAccessibilityNodeInfosByText(text).first { it.text?.toString() == text && it.isClickable }
        node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }
    @Test fun bulkDeletionRequiresConfirmationAndCancelDoesNothing() = runBlocking {
        val i = InstrumentationRegistry.getInstrumentation()
        val activity = i.startActivitySync(Intent(i.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        val repo = (i.targetContext.applicationContext as CardManagerApp).repository
        repo.ensureDefaultTypes()
        val backup = repo.exportBackup()
        try {
            val type = repo.addType("批量回归")
            repo.importCodes(type.key, "BULK-UI-ONE\nBULK-UI-TWO")
            i.runOnMainSync {
                InventoryBulkDialog.newInstance(type.key, type.name).showNow(activity.supportFragmentManager, "bulk-qa")
            }
            window("BULK-UI-ONE")
            i.runOnMainSync { activity.supportFragmentManager.findFragmentByTag("bulk-qa")!!.requireView()
                .findViewById<View>(R.id.bulkSelectAll).performClick() }
            i.runOnMainSync { activity.supportFragmentManager.findFragmentByTag("bulk-qa")!!.requireView()
                .findViewById<View>(R.id.bulkDelete).performClick() }
            window("确认删除 2 张卡密？")
            assertEquals(2, repo.exportBackup().cardCodes.count { it.type == type.key })
            click("取消")
            assertEquals(2, repo.exportBackup().cardCodes.count { it.type == type.key })
            i.runOnMainSync { activity.supportFragmentManager.findFragmentByTag("bulk-qa")!!.requireView()
                .findViewById<View>(R.id.bulkDelete).performClick() }
            click("确认删除")
            window("已删除 2 张卡密")
            assertEquals(0, repo.exportBackup().cardCodes.count { it.type == type.key })
        } finally {
            i.runOnMainSync {
                (activity.supportFragmentManager.findFragmentByTag("bulk-qa") as? InventoryBulkDialog)?.dismissNow()
                activity.finish()
            }
            repo.restoreBackup(backup, true)
        }
    }
}
