package com.example.cardmanager.ui

import android.content.Intent
import android.view.View
import android.widget.EditText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.MainActivity
import com.example.cardmanager.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InventoryImportUiTest {
    @Test fun inlineDatesShowRecognitionAndMalformedLineDisablesImport() {
        val i = InstrumentationRegistry.getInstrumentation()
        val activity = i.startActivitySync(Intent(i.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        val date = com.example.cardmanager.util.ExpiryText.format(System.currentTimeMillis() + 3_600_000)
        try {
            i.runOnMainSync {
                CardImportDialog.newInstance("A", "类型 A", null).showNow(activity.supportFragmentManager, "import-inline")
                val root = activity.supportFragmentManager.findFragmentByTag("import-inline")!!.requireView()
                root.findViewById<EditText>(R.id.input).setText("QA-PARSER-UI-A----$date\nQA-PARSER-UI-B----$date")
            }
            var ready = false
            repeat(50) {
                i.runOnMainSync {
                    val root = activity.supportFragmentManager.findFragmentByTag("import-inline")!!.requireView()
                    ready = root.findViewById<View>(R.id.importConfirm).isEnabled
                }
                if (!ready) Thread.sleep(100)
            }
            assertTrue(ready)
            i.runOnMainSync {
                val root = activity.supportFragmentManager.findFragmentByTag("import-inline")!!.requireView()
                assertTrue(root.findViewById<android.widget.TextView>(R.id.counter).text.toString().contains("2 张卡密各自的到期时间"))
                root.findViewById<EditText>(R.id.input).setText("QA-PARSER-UI-A----$date\nQA-PARSER-UI-B----wrong")
                assertFalse(root.findViewById<View>(R.id.importConfirm).isEnabled)
                assertTrue(root.findViewById<android.widget.TextView>(R.id.counter).text.toString().contains("第 2 行"))
            }
        } finally {
            i.runOnMainSync {
                (activity.supportFragmentManager.findFragmentByTag("import-inline") as? CardImportDialog)?.dismissNow()
                activity.finish()
            }
        }
    }

    @Test fun expiryRemainsAboveInputAndVisibleWithKeyboard() {
        val i = InstrumentationRegistry.getInstrumentation()
        val activity = i.startActivitySync(Intent(i.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        try {
            i.runOnMainSync {
                CardImportDialog.newInstance("A", "类型 A", null).showNow(activity.supportFragmentManager, "import-qa")
            }
            i.waitForIdleSync()
            i.runOnMainSync {
                val dialog = activity.supportFragmentManager.findFragmentByTag("import-qa") as CardImportDialog
                val root = dialog.requireView()
                val expiry = root.findViewById<View>(R.id.expiry)
                val input = root.findViewById<EditText>(R.id.input)
                val a = IntArray(2); val b = IntArray(2)
                expiry.getLocationOnScreen(a); input.getLocationOnScreen(b)
                assertTrue(a[1] < b[1])
                input.requestFocus()
                (activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
                    as android.view.inputmethod.InputMethodManager).showSoftInput(input, 0)
            }
            val until = System.currentTimeMillis() + 5000
            var visible = false
            while (!visible && System.currentTimeMillis() < until) {
                i.runOnMainSync {
                    val dialog = activity.supportFragmentManager.findFragmentByTag("import-qa") as CardImportDialog
                    val root = dialog.requireView()
                    val insets = androidx.core.view.ViewCompat.getRootWindowInsets(root)
                    if (insets?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true) {
                        val visibleArea = android.graphics.Rect()
                        root.getWindowVisibleDisplayFrame(visibleArea)
                        val expiry = root.findViewById<View>(R.id.expiry)
                        val pos = IntArray(2); expiry.getLocationOnScreen(pos)
                        visible = visibleArea.contains(pos[0] + expiry.width / 2, pos[1] + expiry.height - 1)
                    }
                }
                if (!visible) Thread.sleep(100)
            }
            assertTrue("Expiry settings must remain visible above the keyboard", visible)
        } finally {
            i.runOnMainSync {
                (activity.supportFragmentManager.findFragmentByTag("import-qa") as? CardImportDialog)?.dismissNow()
                activity.finish()
            }
        }
    }
}
