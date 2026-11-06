package com.example.cardmanager.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.data.AppDatabase
import com.example.cardmanager.util.TemplatePolicy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONObject

@RunWith(AndroidJUnit4::class)
class TemplateSettingsTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun mergeKeepsImportedEffectiveTextWhenSharedTemplatesDiffer() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val repo = CardRepository(db); repo.ensureDefaultTypes()
            val local = repo.rawTemplate("A")!!
            repo.saveTemplateSettings(local.copy(type = TemplatePolicy.SHARED, content = "本机 {card_code}"))
            val importedShared = local.copy(type = TemplatePolicy.SHARED, content = "备份 {card_code}")
            repo.restoreBackup(BackupData(exportedAt = 1, cardCodes = emptyList(), deliveryRecords = emptyList(),
                templates = listOf(importedShared, local.copy(inheritContent = true))), false)
            assertEquals("本机 {card_code}", repo.rawTemplate(TemplatePolicy.SHARED)!!.content)
            assertEquals("备份 {card_code}", repo.templateFor("A")!!.content)
            assertFalse(repo.rawTemplate("A")!!.inheritContent)
        } finally { db.close() }
    }
    @Test fun migrationPreservesLegacyTemplateAndAddsIndependentFlags() = runBlocking {
        val name = "template-migration-qa.db"
        context.deleteDatabase(name)
        val schema = JSONObject(InstrumentationRegistry.getInstrumentation().context.assets
            .open("com.example.cardmanager.data.AppDatabase/4.json").bufferedReader().readText()).getJSONObject("database")
        val sqlite = context.openOrCreateDatabase(name, 0, null)
        val entities = schema.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            val table = entity.getString("tableName")
            sqlite.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
            val indices = entity.getJSONArray("indices")
            for (j in 0 until indices.length()) sqlite.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
        }
        sqlite.execSQL("INSERT INTO card_templates(type,name,content,tutorialUrl,disclaimer,updatedAt) VALUES('A','原模板','保留 {card_code}','原链接','原声明',123)")
        sqlite.execSQL("INSERT INTO card_codes(id,code,type,status,importedAt) VALUES(1,'LEGACY-CARD','A','SHIPPED',123)")
        sqlite.execSQL("INSERT INTO delivery_records(cardCodeId,code,type,content,createdAt,status) VALUES(1,'LEGACY-CARD','A','历史原文',123,'SHIPPED')")
        sqlite.execSQL("INSERT INTO quick_snippets(title,content,createdAt,updatedAt,imagesJson,isPinned) VALUES('原快捷','快捷原文',123,123,'[]',1)")
        sqlite.version = 4; sqlite.close()
        val db = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7).build()
        try {
            val row = db.cardTemplateDao().get("A")!!
            assertEquals("保留 {card_code}", row.content)
            assertEquals("原链接", row.tutorialUrl)
            assertEquals("原声明", row.disclaimer)
            assertEquals(123L, row.updatedAt)
            assertFalse(row.inheritContent || row.inheritTutorial || row.inheritDisclaimer)
            val legacyCard = db.cardCodeDao().getAll().single()
            assertEquals("LEGACY-CARD", legacyCard.code)
            assertNull(legacyCard.expiresAt)
            assertEquals("历史原文", db.deliveryRecordDao().getAll().single().content)
            assertEquals("快捷原文", db.quickSnippetDao().getAll().single().content)
            assertTrue(db.quickSnippetDao().getAll().single().isPinned)
        } finally { db.close(); context.deleteDatabase(name) }
    }
    @Test fun sharedEditsReachPreviewAndDeliveryButNeverRewriteHistory() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val repo = CardRepository(db); repo.ensureDefaultTypes()
            val legacy = repo.rawTemplate("A")!!
            repo.saveTemplateSettings(legacy.copy(type = TemplatePolicy.SHARED, name = "通用", content = "公共 {card_code}", tutorialUrl = "公共链接"))
            assertEquals(legacy, repo.rawTemplate("A"))
            repo.saveTemplateSettings(legacy.copy(inheritContent = true, tutorialUrl = ""))
            repo.importCodes("A", "FIRST\nSECOND")
            val first = (repo.deliver("A") as DeliverOutcome.Success).record
            assertEquals("公共 FIRST", first.content)
            repo.saveTemplateSettings(repo.rawTemplate(TemplatePolicy.SHARED)!!.copy(content = "新公共 {card_code}"))
            assertEquals(first.content, (repo.deliver("A") as DeliverOutcome.Success).record.content)
            assertEquals("新公共 {card_code}", repo.observeTemplates().first().first { it.type == "A" }.content)
            assertEquals("", repo.templateFor("A")!!.tutorialUrl)
            repo.markShipped(first.id)
            assertEquals("新公共 SECOND", (repo.deliver("A") as DeliverOutcome.Success).record.content)
            val type = repo.addType("新类型")
            assertTrue(repo.rawTemplate(type.key)!!.inheritContent)
            val backup = repo.exportBackup()
            repo.restoreBackup(backup, true)
            assertFalse(repo.allTypes().any { it.key == TemplatePolicy.SHARED })
            assertEquals("新公共 {card_code}", repo.templateFor("A")!!.content)
        } finally { db.close() }
    }
    @Test fun changingSharedMustNotInvalidateAnIndependentEmptyLink() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val repo = CardRepository(db); repo.ensureDefaultTypes()
            val local = repo.rawTemplate("A")!!
            val shared = local.copy(type = TemplatePolicy.SHARED, content = "卡密 {card_code}", tutorialUrl = "https://example.com")
            repo.saveTemplateSettings(shared)
            repo.saveTemplateSettings(local.copy(inheritContent = true, tutorialUrl = ""))
            try {
                repo.saveTemplateSettings(shared.copy(content = "{card_code} {tutorial_link}"))
                fail("Expected unsafe shared edit to be rejected")
            } catch (_: IllegalArgumentException) { }
            assertEquals(shared.content, repo.rawTemplate(TemplatePolicy.SHARED)!!.content)
        } finally { db.close() }
    }
}
