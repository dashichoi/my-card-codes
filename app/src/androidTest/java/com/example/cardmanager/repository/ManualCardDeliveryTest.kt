package com.example.cardmanager.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.data.AppDatabase
import com.example.cardmanager.data.CardCode
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.data.DeliveryRecord
import com.example.cardmanager.data.DeliveryStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ManualCardDeliveryTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: CardRepository

    @Before fun setup() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java
        ).build()
        repository = CardRepository(db)
        repository.ensureDefaultTypes()
    }

    @After fun tearDown() { db.close() }

    @Test fun explicitSelectionReservesChosenCardInsteadOfFirstAndKeepsHistorySnapshot() = runBlocking {
        repository.importCodes("A", "FIRST\nCHOSEN\nLAST")
        val chosen = db.cardCodeDao().findByCode("CHOSEN")!!
        val result = repository.deliver("A", cardId = chosen.id) as DeliverOutcome.Success
        assertEquals(chosen.id, result.record.cardCodeId)
        assertTrue(result.record.content.contains(chosen.code))
        assertEquals(2, result.remaining)
        assertEquals(CardStatus.UNUSED, db.cardCodeDao().findByCode("FIRST")!!.status)
        assertEquals(CardStatus.GENERATED, db.cardCodeDao().findByCode("CHOSEN")!!.status)
        assertEquals(listOf("FIRST", "LAST"), repository.observeAvailableCodes("A").first().map { it.code })
        assertEquals(listOf(result.record), db.deliveryRecordDao().getAll())
    }

    @Test fun omittedSelectionStillUsesImportOrder() = runBlocking {
        repository.importCodes("A", "FIRST\nSECOND")
        assertEquals("FIRST", (repository.deliver("A") as DeliverOutcome.Success).record.code)
    }

    @Test fun wrongTypeExpiredDeletedAndAlreadyGeneratedSelectionsNeverFallback() = runBlocking {
        val now = System.currentTimeMillis()
        val valid = db.cardCodeDao().insert(CardCode(code = "VALID", type = "A"))
        val wrongType = db.cardCodeDao().insert(CardCode(code = "OTHER", type = "B"))
        val expired = db.cardCodeDao().insert(CardCode(code = "EXPIRED", type = "A", expiresAt = now))
        val deleted = db.cardCodeDao().insert(CardCode(code = "DELETED", type = "A"))
        val generated = db.cardCodeDao().insert(CardCode(code = "STALE", type = "A", status = CardStatus.GENERATED))
        db.cardCodeDao().deleteById(deleted)
        for (id in listOf(wrongType, expired, deleted, generated)) {
            assertTrue("id=$id", repository.deliver("A", now = now, cardId = id) is DeliverOutcome.Failed)
            assertEquals(CardStatus.UNUSED, db.cardCodeDao().getAll().first { it.id == valid }.status)
            assertTrue(db.deliveryRecordDao().getAll().isEmpty())
        }
    }

    @Test fun expiryEditedAfterPreviewIsValidatedAgainWhenTakingCard() = runBlocking {
        repository.importCodes("A", "CHOSEN\nFALLBACK")
        val chosen = repository.observeAvailableCodes("A").first().first()
        repository.updateExpiry(chosen.id, System.currentTimeMillis() - 1)
        assertTrue(repository.deliver("A", cardId = chosen.id) is DeliverOutcome.Failed)
        assertTrue(db.cardCodeDao().getAll().all { it.status == CardStatus.UNUSED })
        assertTrue(db.deliveryRecordDao().getAll().isEmpty())
    }

    @Test fun pendingDifferentCardRefusesExplicitChoiceWithoutConsumingSecondCard() = runBlocking {
        repository.importCodes("A", "FIRST\nSECOND")
        val pending = (repository.deliver("A") as DeliverOutcome.Success).record
        val second = db.cardCodeDao().findByCode("SECOND")!!
        assertTrue(repository.deliver("A", cardId = second.id) is DeliverOutcome.Failed)
        assertEquals(CardStatus.UNUSED, db.cardCodeDao().findByCode("SECOND")!!.status)
        assertEquals(listOf(pending), db.deliveryRecordDao().getAll())
    }

    @Test fun samePendingCardReusesOriginalRecordAndTemplateSnapshot() = runBlocking {
        repository.importCodes("A", "FIRST\nSECOND")
        val chosen = db.cardCodeDao().findByCode("SECOND")!!
        val pending = (repository.deliver("A", cardId = chosen.id) as DeliverOutcome.Success).record
        repository.saveTemplate("A", "编辑后", "新文案 {card_code}", "", "")
        val retry = repository.deliver("A", cardId = chosen.id) as DeliverOutcome.Success
        assertEquals(pending, retry.record)
        assertEquals(1, retry.remaining)
        assertEquals(1, db.deliveryRecordDao().getAll().size)
    }

    @Test fun recordInsertFailureRollsBackExplicitReservation() = runBlocking {
        val chosen = db.cardCodeDao().insert(CardCode(code = "CHOSEN", type = "A"))
        val oldRecord = DeliveryRecord(cardCodeId = chosen, code = "CHOSEN", type = "A",
            content = "保留的历史快照", createdAt = 1, status = DeliveryStatus.SHIPPED, shippedAt = 2)
        val recordId = db.deliveryRecordDao().insert(oldRecord)
        assertTrue(repository.deliver("A", cardId = chosen) is DeliverOutcome.Failed)
        val after = db.cardCodeDao().getAll().single()
        assertEquals(CardStatus.UNUSED, after.status)
        assertNull(after.usedAt)
        assertEquals(listOf(oldRecord.copy(id = recordId)), db.deliveryRecordDao().getAll())
    }

    @Test fun availableChoicesExcludeOtherTypesExpiredAndReservedCards() = runBlocking {
        val now = System.currentTimeMillis()
        db.cardCodeDao().insertAll(listOf(
            CardCode(code = "EXPIRED", type = "A", expiresAt = now),
            CardCode(code = "OTHER", type = "B"),
            CardCode(code = "GENERATED", type = "A", status = CardStatus.GENERATED),
            CardCode(code = "SHIPPED", type = "A", status = CardStatus.SHIPPED),
            CardCode(code = "VALID", type = "A", expiresAt = now + 60_000),
            CardCode(code = "UNLIMITED", type = "A")
        ))
        assertEquals(listOf("VALID", "UNLIMITED"), repository.observeAvailableCodes("A").first().map { it.code })
        assertEquals("VALID", repository.observeFirstUnused("A").first()?.code)
    }

    @Test fun availableChoicesExpireWithoutDatabaseWrites() = runBlocking {
        db.cardCodeDao().insert(CardCode(code = "TIMED", type = "A", expiresAt = System.currentTimeMillis() + 1_500))
        assertEquals(1, repository.observeAvailableCodes("A").first().size)
        withTimeout(5_000) { repository.observeAvailableCodes("A").first { it.isEmpty() } }
        assertEquals(CardStatus.UNUSED, db.cardCodeDao().getAll().single().status)
    }

    @Test fun markingSendingCardShippedPreservesRecordIdentityAndContent() = runBlocking {
        repository.importCodes("A", "CHOSEN\nNEXT")
        val pending = (repository.deliver("A") as DeliverOutcome.Success).record
        // A reserved card may expire while the user sends it; shipping still completes that record.
        repository.updateExpiry(pending.cardCodeId, System.currentTimeMillis() - 1)
        assertTrue(repository.markCardShipped(pending.cardCodeId))
        val record = db.deliveryRecordDao().getAll().single()
        assertEquals(pending.copy(status = DeliveryStatus.SHIPPED, shippedAt = record.shippedAt), record)
        assertNotNull(record.shippedAt)
        val card = db.cardCodeDao().findByCode("CHOSEN")!!
        assertEquals(CardStatus.SHIPPED, card.status)
        assertEquals(record.shippedAt, card.shippedAt)
        assertEquals(CardStatus.UNUSED, db.cardCodeDao().findByCode("NEXT")!!.status)
        assertFalse(repository.markCardShipped(pending.cardCodeId))
        assertEquals(record, db.deliveryRecordDao().getAll().single())
    }

    @Test fun shippingRefusesUnusedMissingRecordOrMismatchedRecordWithoutMutating() = runBlocking {
        val unused = db.cardCodeDao().insert(CardCode(code = "UNUSED", type = "A"))
        val orphan = db.cardCodeDao().insert(CardCode(code = "ORPHAN", type = "A", status = CardStatus.GENERATED))
        val mismatch = db.cardCodeDao().insert(CardCode(code = "MISMATCH", type = "A", status = CardStatus.GENERATED))
        db.deliveryRecordDao().insert(DeliveryRecord(cardCodeId = unused, code = "UNUSED", type = "A", content = "保留", createdAt = 1))
        db.deliveryRecordDao().insert(DeliveryRecord(cardCodeId = mismatch, code = "DIFFERENT", type = "B", content = "保留", createdAt = 2))
        val cardsBefore = db.cardCodeDao().getAll()
        val recordsBefore = db.deliveryRecordDao().getAll()
        for (id in listOf(unused, orphan, mismatch, Long.MAX_VALUE)) assertFalse(repository.markCardShipped(id))
        assertEquals(cardsBefore, db.cardCodeDao().getAll())
        assertEquals(recordsBefore, db.deliveryRecordDao().getAll())
    }

    @Test fun shippingRefusesGeneratedCardWhoseRecordIsAlreadyShipped() = runBlocking {
        val cardId = db.cardCodeDao().insert(CardCode(code = "INCONSISTENT", type = "A", status = CardStatus.GENERATED))
        db.deliveryRecordDao().insert(DeliveryRecord(cardCodeId = cardId, code = "INCONSISTENT", type = "A",
            content = "历史快照", createdAt = 1, status = DeliveryStatus.SHIPPED, shippedAt = 2))
        val cardBefore = db.cardCodeDao().getAll().single()
        val recordBefore = db.deliveryRecordDao().getAll().single()
        assertFalse(repository.markCardShipped(cardId))
        assertEquals(cardBefore, db.cardCodeDao().getAll().single())
        assertEquals(recordBefore, db.deliveryRecordDao().getAll().single())
    }

    @Test fun shippingCardWriteFailureRollsBackRecordUpdateInSameTransaction() = runBlocking {
        repository.importCodes("A", "CHOSEN")
        val pending = (repository.deliver("A") as DeliverOutcome.Success).record
        val cardBefore = db.cardCodeDao().getAll().single()
        db.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER reject_card_shipping BEFORE UPDATE OF status ON card_codes
            WHEN NEW.status = 'SHIPPED'
            BEGIN SELECT RAISE(ABORT, 'test shipping failure'); END
        """.trimIndent())
        try {
            repository.markCardShipped(pending.cardCodeId)
            fail("Card update failure must abort the transaction")
        } catch (_: Exception) {
            // The record update happened first, but must roll back with the failed card update.
        }
        assertEquals(pending, db.deliveryRecordDao().getAll().single())
        assertEquals(cardBefore, db.cardCodeDao().getAll().single())
    }
}
