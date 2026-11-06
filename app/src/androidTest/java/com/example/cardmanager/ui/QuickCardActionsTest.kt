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
    @Test fun removingOrPinningFirstItemRefreshesNeighbourSectionHeading() {
        val i=InstrumentationRegistry.getInstrumentation()
        val adapter=com.example.cardmanager.ui.adapter.QuickSnippetAdapter({}, {}, {})
        val a=com.example.cardmanager.data.QuickSnippet(id=1,content="A",createdAt=1,updatedAt=1)
        val b=a.copy(id=2,content="B")
        var rebound=false
        i.runOnMainSync { adapter.registerAdapterDataObserver(object:androidx.recyclerview.widget.RecyclerView.AdapterDataObserver() {
            override fun onItemRangeChanged(start:Int,count:Int) { if(start==0&&count>0) rebound=true }
        }) }
        fun submit(rows:List<com.example.cardmanager.data.QuickSnippet>) {
            val latch=java.util.concurrent.CountDownLatch(1)
            i.runOnMainSync { adapter.submitList(rows) { latch.countDown() } }
            assertTrue(latch.await(5,java.util.concurrent.TimeUnit.SECONDS))
            i.waitForIdleSync()
        }
        submit(listOf(a,b));rebound=false
        submit(listOf(b))
        assertTrue("Deleting the section's first row must refresh its unchanged neighbour",rebound)
        submit(listOf(a,b));rebound=false
        submit(listOf(a.copy(isPinned=true),b))
        assertTrue("Pinning the first row must refresh the new recent-section boundary",rebound)
        i.runOnMainSync {
            val c=ContextThemeWrapper(i.targetContext,R.style.Theme_CardManager)
            val holder=adapter.onCreateViewHolder(android.widget.FrameLayout(c),0)
            adapter.onBindViewHolder(holder,1)
            assertEquals(android.view.View.VISIBLE,holder.binding.sectionHeading.visibility)
            assertEquals("最近使用",holder.binding.sectionHeading.text.toString())
        }
    }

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
