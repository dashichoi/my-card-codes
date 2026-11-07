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

    /** 设计取舍：整卡点击=复制，右侧缩略图=图片详情，铅笔=编辑，三者互不干扰。 */
    @Test fun cardTapCopiesWhileImageAndEditStaySeparateTargets() {
        val i=InstrumentationRegistry.getInstrumentation()
        val c=ContextThemeWrapper(i.targetContext,R.style.Theme_CardManager)
        var copied:com.example.cardmanager.data.QuickSnippet?=null
        var opened:com.example.cardmanager.data.QuickSnippet?=null
        var edited:com.example.cardmanager.data.QuickSnippet?=null
        var pinned:com.example.cardmanager.data.QuickSnippet?=null
        val adapter=com.example.cardmanager.ui.adapter.QuickSnippetAdapter(onOpen={opened=it},onEdit={edited=it},onPin={pinned=it},onCopy={copied=it})
        // ImageNames 只接受 64 位十六进制哈希 + 扩展名
        val imageName = "a".repeat(64) + ".jpg"
        val snippet=com.example.cardmanager.data.QuickSnippet(id=7L,content="备用邮箱 test@example.com",
            createdAt=1L,updatedAt=1L,imagesJson=com.example.cardmanager.util.ImageNames.encode(listOf(imageName)))
        i.runOnMainSync {
            adapter.submitList(listOf(snippet))
            val parent=android.widget.FrameLayout(c)
            val holder=adapter.onCreateViewHolder(parent,0)
            adapter.onBindViewHolder(holder,0)
            val preview=holder.binding.imagePreview
            val edit=holder.binding.btnEdit
            assertNotSame("图片入口与编辑入口必须是各自独立的点击区",preview,edit)
            assertEquals(android.view.View.VISIBLE,preview.visibility)
            holder.itemView.performClick()
            assertEquals("点击卡片正文应复制",snippet,copied)
            assertEquals("复制不应顺带打开详情",null,opened)
            preview.performClick()
            assertEquals("点击缩略图应打开图片详情",snippet,opened)
            edit.performClick()
            assertEquals("点击铅笔应进入编辑",snippet,edited)
        }
    }
}
