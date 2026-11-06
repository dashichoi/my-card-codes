package com.example.cardmanager.ui

import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.MainActivity
import com.example.cardmanager.R
import com.google.android.material.bottomnavigation.BottomNavigationView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Safe release-device smoke: no fixtures, backup restore, clipboard or business actions. */
@RunWith(AndroidJUnit4::class)
class RealDeviceReadOnlySmokeTest {
    @Test fun existingDataFivePagesOpenWithoutBusinessMutations() {
        val i=InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            for (id in listOf(R.id.nav_deliver,R.id.nav_inventory,R.id.nav_quick,R.id.nav_history,R.id.nav_template)) {
                scenario.onActivity { it.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId=id }
                i.waitForIdleSync()
                Thread.sleep(700)
                scenario.onActivity {
                    assertEquals(id,it.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId)
                    val tag=when(id) {
                        R.id.nav_inventory->"tab_inventory"
                        R.id.nav_quick->"tab_quick"
                        R.id.nav_history->"tab_history"
                        R.id.nav_template->"tab_template"
                        else->"tab_deliver"
                    }
                    val page=it.supportFragmentManager.findFragmentByTag(tag)
                    assertNotNull(page)
                    assertTrue(page!!.requireView().isShown)
                    assertEquals(View.VISIBLE,it.findViewById<View>(R.id.bottomNav).visibility)
                }
            }
        }
    }
}
