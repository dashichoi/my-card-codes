package com.example.cardmanager.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.data.AppDatabase
import com.example.cardmanager.util.ExpiryText
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InlineExpiryRepositoryTest {
    @Test fun savesCodeAndPerCardDeadlineSeparatelyWithoutOverwritingDuplicates() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        try {
            val repo = CardRepository(db)
            repo.ensureDefaultTypes()
            val first = ExpiryText.parse(ExpiryText.format(System.currentTimeMillis() + 3_600_000))
            val second = first + 1000
            val fallback = first + 2000
            val raw = "QA-A----${ExpiryText.format(first)}\nQA-B----${ExpiryText.format(second)}\nQA-C"
            assertEquals(3, repo.importCodes("A", raw, fallback).added)
            assertEquals(first, db.cardCodeDao().findByCode("QA-A")!!.expiresAt)
            assertEquals(second, db.cardCodeDao().findByCode("QA-B")!!.expiresAt)
            assertEquals(fallback, db.cardCodeDao().findByCode("QA-C")!!.expiresAt)
            assertNull(db.cardCodeDao().findByCode("QA-A----${ExpiryText.format(first)}"))
            assertEquals(0, repo.importCodes("A", "QA-A----${ExpiryText.format(second)}").added)
            assertEquals(first, db.cardCodeDao().findByCode("QA-A")!!.expiresAt)
        } finally { db.close() }
    }
    @Test fun malformedAndExpiredBatchesNeverPartiallyWrite() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        try {
            val repo = CardRepository(db)
            val expired = ExpiryText.format(System.currentTimeMillis() - 60_000)
            for (raw in listOf("QA-VALID\nQA-BAD----wrong", "QA-VALID\nQA-OLD----$expired")) {
                try { repo.importCodes("A", raw); fail("Bad batch must be rejected") }
                catch (e: IllegalArgumentException) { assertTrue(e.message.orEmpty().contains("第 2 行")) }
                assertTrue(db.cardCodeDao().getAll().isEmpty())
            }
        } finally { db.close() }
    }
}
