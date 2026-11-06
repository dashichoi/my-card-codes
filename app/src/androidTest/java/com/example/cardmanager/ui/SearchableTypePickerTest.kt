package com.example.cardmanager.ui

import android.content.Intent
import android.view.View
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SearchableTypePickerTest {
    @Test fun searchSelectAndCancelKeepBothPagesAndStockConsistent()=runBlocking<Unit> {
        check(android.os.Build.MODEL.contains("sdk",true))
        val i=InstrumentationRegistry.getInstrumentation()
        val app=i.targetContext.applicationContext as CardManagerApp
        val repo=app.repository
        repo.ensureDefaultTypes()
        val backup=repo.exportBackup(); val oldType=app.prefs.selectedType
        var activity:MainActivity?=null
        fun id(name:String)=i.targetContext.resources.getIdentifier(name,"id",i.targetContext.packageName)
        fun await(block:()->Unit) {
            var last:AssertionError?=null
            repeat(80) {
                i.runOnMainSync { try { block(); last=null } catch(e:AssertionError) { last=e } }
                if(last==null)return
                Thread.sleep(100)
            }
            throw last!!
        }
        try {
            val first=repo.addType("类型选择基准")
            val target=repo.addType("专用类型搜索验证")
            repo.importCodes(target.key,"QA-PICK-TYPE-01\nQA-PICK-TYPE-02")
            app.prefs.selectedType=first.key
            activity=i.startActivitySync(Intent(i.targetContext,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
            fun page(tag:String)=activity!!.supportFragmentManager.findFragmentByTag(tag)!!
            await { assertNotNull("Current type picker must replace sliding tabs",page("tab_deliver").requireView().findViewById<View>(id("typePicker"))) }
            i.runOnMainSync { page("tab_deliver").requireView().findViewById<View>(id("typePicker")).performClick() }
            await {
                val dialog=page("tab_deliver").childFragmentManager.findFragmentByTag("type-picker")
                assertNotNull(dialog?.view)
                dialog!!.requireView().findViewById<EditText>(id("typeSearchInput")).setText("不存在的类型关键词")
                assertEquals(0,dialog.requireView().findViewById<ListView>(id("typeChoiceList")).adapter.count)
                dialog!!.requireView().findViewById<EditText>(id("typeSearchInput")).setText("专用类型")
                assertEquals(1,dialog.requireView().findViewById<ListView>(id("typeChoiceList")).adapter.count)
            }
            i.runOnMainSync {
                val root=page("tab_deliver").childFragmentManager.findFragmentByTag("type-picker")!!.requireView()
                val list=root.findViewById<ListView>(id("typeChoiceList"))
                list.performItemClick(list.adapter.getView(0,null,list),0,list.adapter.getItemId(0))
            }
            await {
                assertEquals(target.key,app.prefs.selectedType)
                val root=page("tab_deliver").requireView()
                assertEquals(target.name,root.findViewById<TextView>(id("currentTypeName")).text.toString())
                assertEquals("2 张可用",root.findViewById<TextView>(id("currentTypeCount")).text.toString())
            }
            i.runOnMainSync { activity!!.openInventory(target.key) }
            await { assertEquals(target.name,page("tab_inventory").requireView().findViewById<TextView>(id("currentTypeName")).text.toString()) }
            i.runOnMainSync { page("tab_inventory").requireView().findViewById<View>(id("typePicker")).performClick() }
            await {
                val dialog=page("tab_inventory").childFragmentManager.findFragmentByTag("type-picker")
                assertNotNull(dialog?.view)
                dialog!!.requireView().findViewById<View>(id("typePickerClose")).performClick()
            }
            assertEquals(target.key,app.prefs.selectedType)
            assertTrue(repo.exportBackup().cardCodes.filter { it.type==target.key }.all { it.status==com.example.cardmanager.data.CardStatus.UNUSED })
        } finally {
            i.runOnMainSync { activity?.finish() }
            repo.restoreBackup(backup,true);app.prefs.selectedType=oldType
        }
    }
}
