package com.example.cardmanager.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.data.AppDatabase
import com.example.cardmanager.data.CardCode
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.data.DeliveryRecord
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BulkCardOperationsTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: CardRepository

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java
        ).build()
        repository = CardRepository(db)
    }

    @After fun tearDown() { db.close() }

    private suspend fun assertRejected(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected the entire bulk operation to be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected: nothing in the selected set may be changed.
        }
    }

    @Test fun expiryUpdateAndClearIncludeExpiredUnusedButOnlySelectedCards() = runBlocking {
        val dao = db.cardCodeDao()
        val expired = dao.insert(CardCode(code = "EXPIRED", type = "A", expiresAt = 1L))
        val unused = dao.insert(CardCode(code = "UNUSED", type = "A"))
        dao.insert(CardCode(code = "UNSELECTED", type = "A", expiresAt = 2L))
        dao.insert(CardCode(code = "OTHER-TYPE", type = "B"))
        dao.insert(CardCode(code = "RESERVED", type = "A", status = CardStatus.GENERATED))
        val before = dao.getAll()
        val selected = listOf(expired, unused)
        val deadline = System.currentTimeMillis() + 600_000

        assertEquals(2, repository.bulkUpdateExpiry("A", selected, deadline))
        assertEquals(before.map { if (it.id in selected) it.copy(expiresAt = deadline) else it }, dao.getAll())
        assertEquals(2, repository.bulkUpdateExpiry("A", selected, null))
        assertEquals(before.map { if (it.id in selected) it.copy(expiresAt = null) else it }, dao.getAll())
    }

    @Test fun nonFutureDeadlineRejectsWholeSelection() = runBlocking {
        val dao = db.cardCodeDao()
        val ids = dao.insertAll(listOf(CardCode(code = "ONE", type = "A"), CardCode(code = "TWO", type = "A")))
        val before = dao.getAll()
        for (deadline in listOf(0L, System.currentTimeMillis())) {
            assertRejected { repository.bulkUpdateExpiry("A", ids, deadline) }
            assertEquals(before, dao.getAll())
        }
    }

    @Test fun deletedSelectedIdRejectsBothOperationsWithoutPartialChanges() = runBlocking {
        val dao = db.cardCodeDao()
        val ids = dao.insertAll(listOf(CardCode(code = "ONE", type = "A"), CardCode(code = "TWO", type = "A")))
        dao.deleteById(ids.last())
        val before = dao.getAll()

        assertRejected { repository.bulkUpdateExpiry("A", ids, System.currentTimeMillis() + 600_000) }
        assertEquals(before, dao.getAll())
        assertRejected { repository.bulkDeleteCodes("A", ids) }
        assertEquals(before, dao.getAll())
    }

    @Test fun wrongTypeSelectedIdRejectsBothOperationsWithoutPartialChanges() = runBlocking {
        val dao = db.cardCodeDao()
        val selected = listOf(
            dao.insert(CardCode(code = "A-ONE", type = "A")),
            dao.insert(CardCode(code = "B-ONE", type = "B"))
        )
        val before = dao.getAll()

        assertRejected { repository.bulkUpdateExpiry("A", selected, null) }
        assertEquals(before, dao.getAll())
        assertRejected { repository.bulkDeleteCodes("A", selected) }
        assertEquals(before, dao.getAll())
    }

    @Test fun newlyReservedOrShippedSelectionRejectsBothOperationsAndPreservesRecords() = runBlocking {
        val dao = db.cardCodeDao()
        val available = dao.insert(CardCode(code = "AVAILABLE", type = "A"))
        val reserved = dao.insert(CardCode(code = "RESERVED", type = "A"))
        val shipped = dao.insert(CardCode(code = "SHIPPED", type = "A"))
        // These IDs were selected while UNUSED, then changed before confirmation.
        dao.markGenerated(reserved, CardStatus.GENERATED, System.currentTimeMillis())
        dao.markShipped(shipped, System.currentTimeMillis())
        db.deliveryRecordDao().insert(DeliveryRecord(
            cardCodeId = reserved, code = "RESERVED", type = "A", content = "Saved delivery", createdAt = 1L
        ))
        val before = dao.getAll()
        val records = db.deliveryRecordDao().getAll()

        for (protectedId in listOf(reserved, shipped)) {
            val selected = listOf(available, protectedId)
            assertRejected { repository.bulkUpdateExpiry("A", selected, null) }
            assertEquals(before, dao.getAll())
            assertRejected { repository.bulkDeleteCodes("A", selected) }
            assertEquals(before, dao.getAll())
            assertEquals(records, db.deliveryRecordDao().getAll())
        }
    }

    @Test fun deleteIncludesExpiredUnusedAndPreservesUnselectedCardsAndAllDeliveryRecords() = runBlocking {
        val dao = db.cardCodeDao()
        val expired = dao.insert(CardCode(code = "EXPIRED", type = "A", expiresAt = 1L))
        val unused = dao.insert(CardCode(code = "UNUSED", type = "A"))
        dao.insert(CardCode(code = "UNSELECTED", type = "A"))
        val reserved = dao.insert(CardCode(code = "RESERVED", type = "A", status = CardStatus.GENERATED))
        dao.insert(CardCode(code = "SHIPPED", type = "A", status = CardStatus.SHIPPED))
        dao.insert(CardCode(code = "OTHER-TYPE", type = "B"))
        // Even legacy history attached to an UNUSED card must never be deleted.
        for ((id, code) in listOf(expired to "EXPIRED", reserved to "RESERVED")) {
            db.deliveryRecordDao().insert(DeliveryRecord(
                cardCodeId = id, code = code, type = "A", content = "History $code", createdAt = id
            ))
        }
        val selected = listOf(expired, unused)
        val before = dao.getAll()
        val records = db.deliveryRecordDao().getAll()

        assertEquals(2, repository.bulkDeleteCodes("A", selected))
        assertEquals(before.filterNot { it.id in selected }, dao.getAll())
        assertEquals(records, db.deliveryRecordDao().getAll())
    }

    @Test fun emptySelectionsAreNoOps() = runBlocking {
        db.cardCodeDao().insert(CardCode(code = "UNCHANGED", type = "A"))
        val before = db.cardCodeDao().getAll()
        assertEquals(0, repository.bulkUpdateExpiry("A", emptyList(), null))
        assertEquals(0, repository.bulkUpdateExpiry("A", emptyList(), 0L))
        assertEquals(0, repository.bulkDeleteCodes("A", emptyList()))
        assertEquals(before, db.cardCodeDao().getAll())
    }

    @Test fun duplicateIdsCountEachSelectedCardOnlyOnce() = runBlocking {
        val id = db.cardCodeDao().insert(CardCode(code = "ONE", type = "A"))
        assertEquals(1, repository.bulkUpdateExpiry("A", listOf(id, id), null))
        assertEquals(1, repository.bulkDeleteCodes("A", listOf(id, id)))
    }

    @Test fun largeSelectionIsValidatedCompletelyBeforeAnyChunkIsChanged() = runBlocking {
        val dao = db.cardCodeDao()
        val ids = dao.insertAll((1..1_001).map { CardCode(code = "CARD-$it", type = "A") })
        val deadline = System.currentTimeMillis() + 600_000
        assertEquals(ids.size, repository.bulkUpdateExpiry("A", ids, deadline))
        assertTrue(dao.getAll().all { it.expiresAt == deadline })

        dao.deleteById(ids.last())
        val before = dao.getAll()
        assertRejected { repository.bulkUpdateExpiry("A", ids, null) }
        assertEquals(before, dao.getAll())
        assertRejected { repository.bulkDeleteCodes("A", ids) }
        assertEquals(before, dao.getAll())
        assertEquals(before.size, repository.bulkDeleteCodes("A", ids.dropLast(1)))
        assertTrue(dao.getAll().isEmpty())
    }
}
