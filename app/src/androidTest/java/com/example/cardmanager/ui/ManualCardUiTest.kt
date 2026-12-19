package com.example.cardmanager.ui

import android.content.Intent
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.MainActivity
import com.example.cardmanager.R
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ManualCardUiTest {
    @Test fun inventoryHandoffPreviewsChosenCardWithoutReservingIt() = runBlocking {
        val i = InstrumentationRegistry.getInstrumentation()
        val activity = i.startActivitySync(Intent(i.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        val repo = (i.targetContext.applicationContext as CardManagerApp).repository
        repo.ensureDefaultTypes()
        val original = repo.exportBackup()
        try {
            val type = repo.addType("选卡回归")
            repo.importCodes(type.key, "QA-CHOOSE-FIRST\nQA-CHOOSE-SECOND")
            val second = repo.exportBackup().cardCodes.first { it.code == "QA-CHOOSE-SECOND" }
            i.runOnMainSync { activity.openDelivery(type.key, second.id) }
            var visible = false
            repeat(60) {
                i.runOnMainSync {
                    val f = activity.supportFragmentManager.findFragmentByTag("tab_deliver")
                    val texts = ArrayList<View>()
                    f?.view?.findViewsWithText(texts, "QA-CHOOSE-SECOND", View.FIND_VIEWS_WITH_TEXT)
                    visible = texts.isNotEmpty()
                }
                if (!visible) Thread.sleep(100)
            }
            assertTrue("Chosen card should be previewed", visible)
            assertTrue(repo.exportBackup().deliveryRecords.none { it.type == type.key })
            assertEquals(com.example.cardmanager.data.CardStatus.UNUSED,
                repo.exportBackup().cardCodes.first { it.id == second.id }.status)
            i.runOnMainSync { activity.findViewById<View>(R.id.btnPrimary).performClick() }
            var confirm: android.view.accessibility.AccessibilityNodeInfo? = null
            repeat(50) {
                val root = i.uiAutomation.rootInActiveWindow
                confirm = root?.findAccessibilityNodeInfosByText("确认发货")?.firstOrNull { it.isClickable && it.text?.toString() == "确认发货" }
                if (confirm == null) Thread.sleep(100)
            }
            assertNotNull(confirm)
            assertTrue(repo.exportBackup().deliveryRecords.none { it.type == type.key })
            confirm!!.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
            val record = withTimeout(5_000) { repo.observeLatestRecord(type.key).first { it != null } }!!
            assertEquals(second.id, record.cardCodeId)
            assertEquals(com.example.cardmanager.data.DeliveryStatus.SHIPPED, record.status)
            assertEquals(com.example.cardmanager.data.CardStatus.SHIPPED,
                repo.exportBackup().cardCodes.first { it.id == second.id }.status)
            assertEquals(com.example.cardmanager.data.CardStatus.UNUSED,
                repo.exportBackup().cardCodes.first { it.code == "QA-CHOOSE-FIRST" }.status)
        } finally {
            i.runOnMainSync { activity.finish() }
            repo.restoreBackup(original, true)
        }
    }

    @Test fun handoffConflictNeverCopiesAnotherCardOrSilentlyQueuesTheRequestedOne() = runBlocking {
        val i = InstrumentationRegistry.getInstrumentation()
        val activity = i.startActivitySync(Intent(i.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        val repo = (i.targetContext.applicationContext as CardManagerApp).repository
        repo.ensureDefaultTypes()
        val original = repo.exportBackup()
        try {
            val type = repo.addType("冲突回归")
            repo.importCodes(type.key, "QA-PENDING\nQA-REQUESTED")
            val pending = (repo.deliver(type.key) as com.example.cardmanager.repository.DeliverOutcome.Success).record
            val requested = repo.exportBackup().cardCodes.first { it.code == "QA-REQUESTED" }
            i.runOnMainSync { activity.openDelivery(type.key, requested.id) }
            i.waitForIdleSync()
            lateinit var vm: DeliverViewModel
            i.runOnMainSync {
                vm = ViewModelProvider(activity.supportFragmentManager.findFragmentByTag("tab_deliver")!!)[DeliverViewModel::class.java]
            }
            withTimeout(5_000) { vm.uiState.first { it.selectionConflict } }
            i.runOnMainSync {
                val clipboard = activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("QA", "QA-SENTINEL"))
                activity.findViewById<View>(R.id.btnPrimary).performClick()
            }
            i.waitForIdleSync()
            i.runOnMainSync {
                val clipboard = activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                assertEquals("QA-SENTINEL", clipboard.primaryClip!!.getItemAt(0).text.toString())
            }
            repo.markShipped(pending.id)
            val blocked = withTimeout(5_000) { vm.uiState.first { it.currentRecord == null && it.selectionConflict } }
            assertNull(blocked.nextCard)
            assertEquals(com.example.cardmanager.data.CardStatus.UNUSED,
                repo.exportBackup().cardCodes.first { it.id == requested.id }.status)
        } finally {
            i.runOnMainSync { activity.finish() }
            repo.restoreBackup(original, true)
        }
    }
}
