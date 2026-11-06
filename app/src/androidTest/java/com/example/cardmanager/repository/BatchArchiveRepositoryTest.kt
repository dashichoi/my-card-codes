package com.example.cardmanager.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.data.*
import com.example.cardmanager.util.BackupJson
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BatchArchiveRepositoryTest {
    @Test fun batchesAndArchiveSurviveBackupRoundTrip() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        try {
            val repo = CardRepository(db)
            repo.ensureDefaultTypes()
            db.cardCodeDao().insert(CardCode(code = "legacy", type = "B"))
            repo.importCodes("A", "one\ntwo")
            val first = db.cardCodeDao().findByCode("one")!!
            val second = db.cardCodeDao().findByCode("two")!!
            assertNotNull(first.importBatchId)
            assertEquals(first.importBatchId, second.importBatchId)
            assertEquals(first.importedAt, second.importedAt)
            assertNull(db.cardCodeDao().findByCode("legacy")!!.importBatchId)
            repo.importCodes("A", "one\nthree")
            assertNotEquals(first.importBatchId, db.cardCodeDao().findByCode("three")!!.importBatchId)
            assertEquals(first.importBatchId, db.cardCodeDao().findByCode("one")!!.importBatchId)
            assertFalse(repo.archiveType("A"))
            db.cardCodeDao().insert(CardCode(code = "expired", type = "B", expiresAt = 1))
            assertFalse(repo.archiveType("B"))
            val pending = repo.addType("Pending")
            db.cardCodeDao().insert(CardCode(code = "sending", type = pending.key, status = CardStatus.GENERATED))
            assertFalse(repo.archiveType(pending.key))
            val orphan = repo.addType("Pending history")
            db.deliveryRecordDao().insert(DeliveryRecord(cardCodeId = 9999, code = "snapshot", type = orphan.key, content = "snapshot", createdAt = 123))
            assertFalse(repo.archiveType(orphan.key))
            val settled = repo.addType("Retained name")
            db.cardCodeDao().insert(CardCode(code = "settled", type = settled.key, status = CardStatus.SHIPPED))
            assertFalse(repo.deleteType(settled.key))
            assertTrue(repo.archiveType(settled.key))
            assertFalse(repo.observeActiveTypes().first().any { it.key == settled.key })
            assertTrue(repo.observeAllTypes().first().first { it.key == settled.key }.isArchived)
            val backup = BackupJson.decode(BackupJson.encode(repo.exportBackup()))
            repo.restoreBackup(backup, true)
            assertEquals(first.importBatchId, db.cardCodeDao().findByCode("one")!!.importBatchId)
            assertNull(db.cardCodeDao().findByCode("legacy")!!.importBatchId)
            assertEquals("Retained name", repo.allTypes().first { it.key == settled.key }.name)
            assertTrue(repo.allTypes().first { it.key == settled.key }.isArchived)
            try { repo.importCodes(settled.key, "forbidden"); fail("Archived import allowed") }
            catch (_: IllegalArgumentException) {}
            assertTrue(repo.unarchiveType(settled.key))
        } finally { db.close() }
    }

    @Test fun versionSixMigrationPreservesRowsWithoutInventingBatches() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "batch-migration-test.db"
        context.deleteDatabase(name)
        val legacy = context.openOrCreateDatabase(name, 0, null)
        legacy.execSQL("CREATE TABLE IF NOT EXISTS `card_codes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `code` TEXT NOT NULL, `type` TEXT NOT NULL, `status` TEXT NOT NULL, `importedAt` INTEGER NOT NULL, `usedAt` INTEGER, `shippedAt` INTEGER, `expiresAt` INTEGER)")
        legacy.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_card_codes_code` ON `card_codes` (`code`)")
        legacy.execSQL("CREATE INDEX IF NOT EXISTS `index_card_codes_type_status` ON `card_codes` (`type`, `status`)")
        legacy.execSQL("CREATE TABLE IF NOT EXISTS `card_templates` (`type` TEXT NOT NULL, `name` TEXT NOT NULL, `content` TEXT NOT NULL, `tutorialUrl` TEXT NOT NULL, `disclaimer` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, `inheritContent` INTEGER NOT NULL DEFAULT 0, `inheritTutorial` INTEGER NOT NULL DEFAULT 0, `inheritDisclaimer` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`type`))")
        legacy.execSQL("CREATE TABLE IF NOT EXISTS `delivery_records` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `cardCodeId` INTEGER NOT NULL, `code` TEXT NOT NULL, `type` TEXT NOT NULL, `content` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `status` TEXT NOT NULL, `shippedAt` INTEGER)")
        legacy.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_delivery_records_cardCodeId` ON `delivery_records` (`cardCodeId`)")
        legacy.execSQL("CREATE INDEX IF NOT EXISTS `index_delivery_records_type_createdAt` ON `delivery_records` (`type`, `createdAt`)")
        legacy.execSQL("CREATE TABLE IF NOT EXISTS `quick_snippets` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `content` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `imagesJson` TEXT NOT NULL DEFAULT '[]', `isPinned` INTEGER NOT NULL DEFAULT 0)")
        legacy.execSQL("CREATE TABLE IF NOT EXISTS `card_types` (`key` TEXT NOT NULL, `name` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`key`))")
        legacy.execSQL("INSERT INTO card_codes (id, code, type, status, importedAt) VALUES (1, 'old', 'A', 'UNUSED', 123)")
        legacy.execSQL("INSERT INTO card_types (`key`, name, sortOrder, createdAt) VALUES ('A', 'Old name', 0, 123)")
        legacy.execSQL("INSERT INTO card_templates VALUES ('A', 'Saved template', 'Code: {card_code}', 'https://example.test/tutorial', 'Saved disclaimer', 456, 1, 0, 1)")
        legacy.execSQL("INSERT INTO quick_snippets VALUES (7, 'Saved title', 'Saved snippet', 111, 222, '[\"saved-image.png\"]', 1)")
        legacy.execSQL("INSERT INTO delivery_records VALUES (9, 1, 'old', 'A', 'Immutable delivery snapshot', 333, 'SHIPPED', 444)")
        legacy.version = 6
        legacy.close()
        val migrated = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_6_7).build()
        try {
            // Opening through Room also validates the complete migrated v7 schema and indexes.
            val sql = migrated.openHelper.writableDatabase
            sql.query("SELECT code, importedAt, importBatchId FROM card_codes").use {
                assertTrue(it.moveToFirst()); assertEquals("old", it.getString(0))
                assertEquals(123L, it.getLong(1)); assertTrue(it.isNull(2))
            }
            sql.query("SELECT name, isArchived FROM card_types").use {
                assertTrue(it.moveToFirst()); assertEquals("Old name", it.getString(0)); assertEquals(0, it.getInt(1))
            }
            sql.query("SELECT type, name, content, tutorialUrl, disclaimer, updatedAt, inheritContent, inheritTutorial, inheritDisclaimer FROM card_templates").use {
                assertTrue(it.moveToFirst())
                assertEquals("A", it.getString(0))
                assertEquals("Saved template", it.getString(1))
                assertEquals("Code: {card_code}", it.getString(2))
                assertEquals("https://example.test/tutorial", it.getString(3))
                assertEquals("Saved disclaimer", it.getString(4))
                assertEquals(456L, it.getLong(5))
                assertEquals(1, it.getInt(6)); assertEquals(0, it.getInt(7)); assertEquals(1, it.getInt(8))
                assertFalse(it.moveToNext())
            }
            sql.query("SELECT id, title, content, createdAt, updatedAt, imagesJson, isPinned FROM quick_snippets").use {
                assertTrue(it.moveToFirst())
                assertEquals(7L, it.getLong(0))
                assertEquals("Saved title", it.getString(1)); assertEquals("Saved snippet", it.getString(2))
                assertEquals(111L, it.getLong(3)); assertEquals(222L, it.getLong(4))
                assertEquals("[\"saved-image.png\"]", it.getString(5)); assertEquals(1, it.getInt(6))
                assertFalse(it.moveToNext())
            }
            sql.query("SELECT id, cardCodeId, code, type, content, createdAt, status, shippedAt FROM delivery_records").use {
                assertTrue(it.moveToFirst())
                assertEquals(9L, it.getLong(0)); assertEquals(1L, it.getLong(1))
                assertEquals("old", it.getString(2)); assertEquals("A", it.getString(3))
                assertEquals("Immutable delivery snapshot", it.getString(4))
                assertEquals(333L, it.getLong(5)); assertEquals("SHIPPED", it.getString(6))
                assertEquals(444L, it.getLong(7))
                assertFalse(it.moveToNext())
            }
        } finally { migrated.close(); context.deleteDatabase(name) }
    }
}
