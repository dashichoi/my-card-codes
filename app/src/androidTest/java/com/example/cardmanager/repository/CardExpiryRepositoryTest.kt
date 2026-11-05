package com.example.cardmanager.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.data.AppDatabase
import com.example.cardmanager.data.CardCode
import com.example.cardmanager.data.CardStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CardExpiryRepositoryTest {
    @Test fun availableStockUpdatesWhenDeadlinePassesWithoutDatabaseWrites() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val repo = CardRepository(db)
            db.cardCodeDao().insert(CardCode(code = "TIMED", type = "A",
                expiresAt = System.currentTimeMillis() + 1_500))
            assertEquals(1, repo.observeUnused("A").first())
            assertEquals(0, withTimeout(5_000) { repo.observeUnused("A").first { it == 0 } })
            assertNotNull(db.cardCodeDao().findByCode("TIMED"))
        } finally { db.close() }
    }

    @Test fun expirationIsExcludedFromStockAndPickupWithoutDeletingCard() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val repo = CardRepository(db)
            repo.ensureDefaultTypes()
            val deadline = System.currentTimeMillis()
            val expiredId = db.cardCodeDao().insert(CardCode(code = "EXPIRED", type = "A", expiresAt = deadline))
            assertEquals(0, db.cardCodeDao().markGenerated(expiredId, CardStatus.GENERATED, deadline))
            repo.importCodes("A", "VALID", deadline + 600_000)
            repo.importCodes("A", "UNLIMITED")
            assertEquals("VALID", repo.observeFirstUnused("A").first()?.code)
            assertEquals(2, repo.observeCounts().first().first { it.type == "A" && it.status == CardStatus.UNUSED }.count)
            val delivered = repo.deliver("A", deadline) as DeliverOutcome.Success
            assertEquals("VALID", delivered.record.code)
            assertEquals(1, delivered.remaining)
            val old = db.cardCodeDao().findByCode("EXPIRED")!!
            assertEquals(CardStatus.UNUSED, old.status)
            assertTrue(repo.updateExpiry(old.id, null))
            assertEquals("EXPIRED", repo.observeFirstUnused("A").first()?.code)
        } finally { db.close() }
    }
}
