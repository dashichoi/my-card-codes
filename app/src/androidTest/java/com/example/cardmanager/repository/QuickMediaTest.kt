package com.example.cardmanager.repository

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.data.AppDatabase
import com.example.cardmanager.data.QuickSnippet
import com.example.cardmanager.util.*
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class QuickMediaTest {
    private lateinit var db: AppDatabase
    private lateinit var store: ImageStore
    private lateinit var repository: CardRepository
    private lateinit var root: File
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun isolatedContext(folder: String): Context {
        val files = File(root, "$folder/files").apply { mkdirs() }
        val cache = File(root, "$folder/cache").apply { mkdirs() }
        return object : ContextWrapper(context) {
            override fun getFilesDir() = files
            override fun getCacheDir() = cache
        }
    }

    @Before fun setup() {
        root = File(context.cacheDir, "media-tests-${UUID.randomUUID()}").apply { mkdirs() }
        store = ImageStore(isolatedContext("source"))
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repository = CardRepository(db, store)
    }
    @After fun tearDown() { db.close(); root.deleteRecursively() }

    private fun png(): ByteArray {
        val bitmap = Bitmap.createBitmap(1000, 500, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 66f }
        canvas.drawText("卡密管家", 48f, 120f, paint)
        canvas.drawText("测试卡密", 48f, 230f, paint)
        canvas.drawText("TEST-ONLY-123", 48f, 350f, paint)
        val bytes = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes)
        bitmap.recycle()
        return bytes.toByteArray()
    }

    @Test fun pinnedItemsSortFirstAndUnpinRestoresRecency() = runBlocking {
        val old = db.quickSnippetDao().insert(QuickSnippet(title = "旧", content = "OLD", createdAt = 1, updatedAt = 1))
        val newer = db.quickSnippetDao().insert(QuickSnippet(title = "新", content = "NEW", createdAt = 2, updatedAt = 2))
        repository.setQuickSnippetPinned(old, true)
        assertEquals(old, db.quickSnippetDao().getAll().first().id)
        repository.setQuickSnippetPinned(old, false)
        assertEquals(newer, db.quickSnippetDao().getAll().first().id)
    }

    @Test fun editingPinnedItemPreservesItsPinAndImages() = runBlocking {
        val name = store.importStream(ByteArrayInputStream(png()), true)
        val images = ImageNames.encode(listOf(name))
        val id = repository.saveQuickSnippet(null, "图片", "", images)
        repository.setQuickSnippetPinned(id, true)
        repository.saveQuickSnippet(id, "已编辑", "文字", images)
        val item = db.quickSnippetDao().getAll().single()
        assertTrue(item.isPinned)
        assertEquals(listOf(name), item.imageNames())
        store.unpin(listOf(name))
    }

    @Test fun privateImageSurvivesOriginalDeletionAndDeduplicates() {
        val original = File(root, "original.png").apply { writeBytes(png()) }
        val name = original.inputStream().use { store.importStream(it, false) }
        val second = original.inputStream().use { store.importStream(it, false) }
        original.delete()
        assertEquals(name, second)
        assertTrue(store.file(name).exists())
        assertTrue(ImageNames.valid(name))
    }

    @Test fun imageDeletionKeepsSharedAndPinnedFiles() = runBlocking {
        val name = store.importStream(ByteArrayInputStream(png()), true)
        val images = ImageNames.encode(listOf(name))
        val first = repository.saveQuickSnippet(null, "1", "", images)
        val second = repository.saveQuickSnippet(null, "2", "", images)
        store.unpin(listOf(name))
        repository.deleteQuickSnippet(first)
        assertTrue(store.file(name).exists())
        store.pin(listOf(name))
        repository.deleteQuickSnippet(second)
        assertTrue(store.file(name).exists())
        store.unpin(listOf(name))
        repository.collectUnusedImages()
        assertFalse(store.file(name).exists())
    }

    @Test fun zipBackupRestoresImageOnlyPinnedSnippetOnAnotherStore() = runBlocking {
        val name = store.importStream(ByteArrayInputStream(png()), true)
        val id = repository.saveQuickSnippet(null, "图片", "", ImageNames.encode(listOf(name)))
        repository.setQuickSnippetPinned(id, true)
        val bytes = ByteArrayOutputStream()
        ImageArchive.write(repository.exportBackup(), store, bytes)
        val other = ImageStore(isolatedContext("restore"))
        val imported = ImageArchive.read(ByteArrayInputStream(bytes.toByteArray()), other)
        val snippet = imported.data.quickSnippets.single()
        assertEquals(listOf(name), snippet.imageNames())
        assertTrue(snippet.isPinned)
        assertArrayEquals(store.file(name).readBytes(), other.file(name).readBytes())
        other.unpin(imported.pinned)
        store.unpin(listOf(name))
    }

    @Test fun missingOrTraversalImageEntriesAreRejected() {
        val name = "a".repeat(64) + ".png"
        val data = BackupData(exportedAt = 1, cardCodes = emptyList(), templates = emptyList(), deliveryRecords = emptyList(),
            quickSnippets = listOf(QuickSnippet(content = "", createdAt = 1, updatedAt = 1, imagesJson = ImageNames.encode(listOf(name)))))
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("backup.json")); zip.write(BackupJson.encode(data).toByteArray()); zip.closeEntry()
            zip.putNextEntry(ZipEntry("images/../../outside.png")); zip.write(png()); zip.closeEntry()
        }
        try { ImageArchive.read(ByteArrayInputStream(bytes.toByteArray()), store); fail("must reject missing image") }
        catch (_: IllegalArgumentException) { }
        catch (_: java.io.IOException) { }
        assertFalse(File(root, "outside.png").exists())
    }

    @Test fun legacyJsonStillImports() {
        val json = """{"app":"cardmanager","version":3,"quickSnippets":[{"title":"旧文案","content":"保留内容"}]}"""
        val result = ImageArchive.read(ByteArrayInputStream(json.toByteArray()), store)
        assertEquals("保留内容", result.data.quickSnippets.single().content)
        assertFalse(result.data.quickSnippets.single().isPinned)
        assertTrue(result.pinned.isEmpty())
    }

    @Test(timeout = 60000) fun bundledChineseOcrRecognizesScreenshotText() = runBlocking {
        val name = store.importStream(ByteArrayInputStream(png()), true)
        val text = ImageOcr.recognize(store.file(name)).replace(Regex("\\s+"), "")
        assertTrue(text, text.contains("测试卡密"))
        assertTrue(text, text.contains("TEST-ONLY-123"))
        store.unpin(listOf(name))
    }

    @Test fun versionThreeDatabaseMigratesWithoutLosingText() = runBlocking {
        val name = "quick-migration-${UUID.randomUUID()}.db"
        try {
            val file = context.getDatabasePath(name)
            val schema = InstrumentationRegistry.getInstrumentation().context.assets
                .open("com.example.cardmanager.data.AppDatabase/3.json").bufferedReader().use { it.readText() }
            SQLiteDatabase.openOrCreateDatabase(file, null).use { sqlite ->
                val entities = JsonParser.parseString(schema).asJsonObject.getAsJsonObject("database").getAsJsonArray("entities")
                entities.forEach { element ->
                    val entity = element.asJsonObject
                    val table = entity.get("tableName").asString
                    sqlite.execSQL(entity.get("createSql").asString.replace("\u0024{TABLE_NAME}", table))
                    entity.getAsJsonArray("indices").forEach { index ->
                        sqlite.execSQL(index.asJsonObject.get("createSql").asString.replace("\u0024{TABLE_NAME}", table))
                    }
                }
                sqlite.execSQL("INSERT INTO quick_snippets(id,title,content,createdAt,updatedAt) VALUES(1,'原文案','原正文',1,2)")
                sqlite.version = 3
            }
            val migrated = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7).build()
            try {
                val item = migrated.quickSnippetDao().getAll().single()
                assertEquals("原正文", item.content)
                assertTrue(item.imageNames().isEmpty())
                assertFalse(item.isPinned)
            } finally { migrated.close() }
        } finally { context.deleteDatabase(name) }
    }
}
