package com.example.cardmanager.ui

import android.view.LayoutInflater
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QuickCardActionsTest {
    @Test fun copyAndDetailsHaveExplicitSeparateTouchTargets() {
        val i=InstrumentationRegistry.getInstrumentation()
        i.runOnMainSync {
            val c=ContextThemeWrapper(i.targetContext,R.style.Theme_CardManager)
            val root=LayoutInflater.from(c).inflate(R.layout.item_quick_snippet,null)
            fun id(n:String)=c.resources.getIdentifier(n,"id",c.packageName)
            val copy=root.findViewById<TextView>(id("btnCopyText"))
            val details=root.findViewById<TextView>(id("btnDetails"))
            assertNotNull("Copy needs explicit entry",copy)
            assertNotNull("Images/details need separate entry",details)
            assertNotSame(copy,details)
            assertTrue(copy.minimumHeight>=48*c.resources.displayMetrics.density-1)
            assertTrue(details.minimumHeight>=48*c.resources.displayMetrics.density-1)
        }
    }
}
