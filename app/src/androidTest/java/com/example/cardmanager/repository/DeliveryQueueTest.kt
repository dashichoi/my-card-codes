package com.example.cardmanager.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.data.AppDatabase
import com.example.cardmanager.data.CardCode
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.data.DeliveryRecord
import com.example.cardmanager.data.DeliveryStatus
import com.example.cardmanager.util.DemoData
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeliveryQueueTest {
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

    private suspend fun take(type: String = "A"): DeliverOutcome.Success {
        val outcome = repository.deliver(type)
        assertTrue(outcome.toString(), outcome is DeliverOutcome.Success)
        return outcome as DeliverOutcome.Success
    }

    @Test fun renamingTypeKeepsDefaultTemplateNameInSyncWithoutChangingContent() = runBlocking {
        val before = repository.templateFor("A")!!
        val editedBody = before.copy(content = "自定义正文：{card_code}", tutorialUrl = "https://example.com/help")
        db.cardTemplateDao().upsert(editedBody)
        repository.renameType("A", "代理 plus")
        val after = repository.templateFor("A")!!
        assertEquals("代理 plus 模板", after.name)
        assertEquals(editedBody.content, after.content)
        assertEquals(editedBody.tutorialUrl, after.tutorialUrl)
        assertEquals(editedBody.disclaimer, after.disclaimer)
        repository.renameType("A", "新代理")
        assertEquals("新代理 模板", repository.templateFor("A")!!.name)
    }

    @Test fun customTemplateNameSurvivesTypeRenameAndStartup() = runBlocking {
        val custom = repository.templateFor("A")!!.copy(name = "我的客户专用模板")
        db.cardTemplateDao().upsert(custom)
        repository.renameType("A", "代理 plus")
        repository.ensureDefaultTypes()
        assertEquals(custom, repository.templateFor("A"))
        assertEquals("代理 plus", db.cardTypeDao().get("A")!!.name)
    }

    @Test fun startupRepairsLegacyDefaultNameWithoutOverwritingBody() = runBlocking {
        val before = repository.templateFor("A")!!.copy(content = "保留旧版正文 {card_code}")
        db.cardTemplateDao().upsert(before)
        db.cardTypeDao().rename("A", "已改过名的类型")
        repository.ensureDefaultTypes()
        assertEquals(before.copy(name = "已改过名的类型 模板"), repository.templateFor("A"))
    }

    @Test fun blankTemplateNameUsesCurrentTypeNameAndContinuesFollowingRenames() = runBlocking {
        val type = repository.addType("新类型")
        repository.saveTemplate(type.key, "  ", "正文 {card_code}", "", "")
        assertEquals("新类型 模板", repository.templateFor(type.key)!!.name)
        repository.renameType(type.key, "另一个类型名")
        assertEquals("另一个类型名 模板", repository.templateFor(type.key)!!.name)
    }

    @Test fun demoCardsHaveTheirOwnTypeAndPreserveRealStock() = runBlocking {
        repository.importCodes("A", "REAL-FIRST\nREAL-SECOND")
        val demoType = repository.ensureDemoData()
        assertNotEquals("A", demoType)
        assertNotEquals("B", demoType)
        assertEquals(DemoData.TYPE_NAME, db.cardTypeDao().get(demoType)?.name)
        assertEquals(DemoData.codes, db.cardCodeDao().getAll().filter { it.type == demoType }.map { it.code })
        assertEquals(2, db.cardCodeDao().count("A", CardStatus.UNUSED))
        assertEquals(3, db.cardCodeDao().count(demoType, CardStatus.UNUSED))
    }

    @Test fun seedingAgainNeverDuplicatesOrResetsShippedSamples() = runBlocking {
        val demoType = repository.ensureDemoData()
        val first = take(demoType).record
        assertTrue(first.content.contains("【测试数据】"))
        repository.markShipped(first.id)
        assertEquals(demoType, repository.ensureDemoData())
        assertEquals(3, repository.allTypes().size)
        assertEquals(3, db.cardCodeDao().getAll().size)
        assertEquals(2, db.cardCodeDao().count(demoType, CardStatus.UNUSED))
        assertEquals(1, db.cardCodeDao().count(demoType, CardStatus.SHIPPED))
        assertEquals(DemoData.codes[1], take(demoType).record.code)
    }

    @Test fun previewDoesNotReserveAndTakeUsesImportOrder() = runBlocking {
        repository.importCodes("A", "FIRST\nSECOND\nTHIRD")
        assertEquals("FIRST", repository.observeFirstUnused("A").first()?.code)
        assertEquals(3, db.cardCodeDao().count("A", CardStatus.UNUSED))
        assertTrue(db.deliveryRecordDao().getAll().isEmpty())
        assertEquals("FIRST", take().record.code)
        assertEquals("SECOND", repository.observeFirstUnused("A").first()?.code)
    }

    @Test fun copyingOrReopeningReusesPendingWithoutConsumingAnotherCard() = runBlocking {
        repository.importCodes("A", "FIRST\nSECOND")
        val first = take().record
        assertEquals(first.id, take().record.id)
        val reopened = CardRepository(db)
        assertEquals(first.id, reopened.observePendingRecord("A").first()?.id)
        assertEquals(first.id, (reopened.deliver("A") as DeliverOutcome.Success).record.id)
        assertEquals(1, db.cardCodeDao().count("A", CardStatus.UNUSED))
        assertEquals(1, db.deliveryRecordDao().getAll().size)
    }

    @Test fun onlyShippingAdvancesQueueAndDoesNotConsumeNextCard() = runBlocking {
        repository.importCodes("A", "FIRST\nSECOND")
        val first = take().record
        assertTrue(repository.markShipped(first.id))
        assertTrue(repository.markShipped(first.id))
        assertEquals(1, db.cardCodeDao().count("A", CardStatus.UNUSED))
        assertEquals(1, db.cardCodeDao().count("A", CardStatus.SHIPPED))
        assertNull(repository.observePendingRecord("A").first())
        assertEquals("SECOND", take().record.code)
        assertEquals(DeliveryStatus.SHIPPED, db.deliveryRecordDao().findById(first.id)?.status)
    }

    @Test fun typeQueuesAreIndependent() = runBlocking {
        repository.importCodes("A", "A-FIRST\nA-SECOND")
        repository.importCodes("B", "B-FIRST\nB-SECOND")
        assertEquals("A-FIRST", take("A").record.code)
        assertEquals("B-FIRST", take("B").record.code)
        assertEquals("A-FIRST", take("A").record.code)
        assertEquals(1, db.cardCodeDao().count("A", CardStatus.UNUSED))
        assertEquals(1, db.cardCodeDao().count("B", CardStatus.UNUSED))
    }

    @Test fun legacyPendingRecordsAreHandledOldestFirst() = runBlocking {
        val newer = db.cardCodeDao().insert(CardCode(code = "NEWER", type = "A", status = CardStatus.GENERATED))
        val older = db.cardCodeDao().insert(CardCode(code = "OLDER", type = "A", status = CardStatus.GENERATED))
        db.deliveryRecordDao().insert(DeliveryRecord(cardCodeId = newer, code = "NEWER", type = "A", content = "NEWER", createdAt = 200))
        db.deliveryRecordDao().insert(DeliveryRecord(cardCodeId = older, code = "OLDER", type = "A", content = "OLDER", createdAt = 100))
        val first = take().record
        assertEquals("OLDER", first.code)
        repository.markShipped(first.id)
        assertEquals("NEWER", take().record.code)
    }

    @Test fun changingTemplateDoesNotChangeCurrentSendingContent() = runBlocking {
        repository.importCodes("A", "FIRST")
        val first = take().record
        repository.saveTemplate("A", "新模板", "已修改 {card_code}", "", "")
        assertEquals(first.content, take().record.content)
    }

    @Test fun invalidTemplateDoesNotReserveOrCreateRecord() = runBlocking {
        repository.importCodes("A", "FIRST")
        repository.saveTemplate("A", "缺少变量", "普通内容", "", "")
        assertTrue(repository.deliver("A") is DeliverOutcome.Failed)
        assertEquals(1, db.cardCodeDao().count("A", CardStatus.UNUSED))
        assertTrue(db.deliveryRecordDao().getAll().isEmpty())
    }

    @Test fun concurrentTakeReservesOnlyOneCard() = runBlocking {
        repository.importCodes("A", "FIRST\nSECOND\nTHIRD")
        val outcomes = List(8) { async { take().record.id } }.awaitAll()
        assertEquals(1, outcomes.toSet().size)
        assertEquals(2, db.cardCodeDao().count("A", CardStatus.UNUSED))
        assertEquals(1, db.deliveryRecordDao().getAll().size)
    }

    @Test fun immediateDeliverShipsDirectlyAndUndoReturnsCardToStock() = runBlocking {
        repository.importCodes("A", "FIRST\nSECOND")
        val outcome = repository.deliver("A", immediate = true) as DeliverOutcome.Success
        assertEquals("FIRST", outcome.record.code)
        assertEquals(DeliveryStatus.SHIPPED, outcome.record.status)
        assertNotNull(outcome.record.shippedAt)
        assertEquals(1, outcome.remaining)
        assertEquals(1, db.cardCodeDao().count("A", CardStatus.UNUSED))
        assertEquals(1, db.cardCodeDao().count("A", CardStatus.SHIPPED))
        assertEquals("SECOND", repository.observeFirstUnused("A").first()?.code)

        val undo = repository.undoDelivery(outcome.record.id)
        assertTrue(undo is UndoOutcome.Success)
        assertEquals("FIRST", (undo as UndoOutcome.Success).code)
        assertFalse(undo.expired)
        assertEquals(2, db.cardCodeDao().count("A", CardStatus.UNUSED))
        assertEquals(0, db.cardCodeDao().count("A", CardStatus.SHIPPED))
        assertTrue(db.deliveryRecordDao().getAll().isEmpty())
        assertEquals("FIRST", repository.observeFirstUnused("A").first()?.code)

        val redeliver = repository.deliver("A", immediate = true) as DeliverOutcome.Success
        assertEquals("FIRST", redeliver.record.code)
        assertEquals(DeliveryStatus.SHIPPED, redeliver.record.status)
    }

    @Test fun undoCardDeliveryRevertsShippedOrGeneratedCardAndDeletesRecord() = runBlocking {
        repository.importCodes("A", "CARD-1")
        val outcome = repository.deliver("A", immediate = true) as DeliverOutcome.Success
        val undo = repository.undoCardDelivery(outcome.record.cardCodeId)
        assertTrue(undo is UndoOutcome.Success)
        assertEquals(1, db.cardCodeDao().count("A", CardStatus.UNUSED))
        assertTrue(db.deliveryRecordDao().getAll().isEmpty())
    }

    @Test fun mergeRestorePreservesOrphanDeliveryRecordsWithoutDuplicates() = runBlocking {
        val orphan = DeliveryRecord(
            id = 10,
            cardCodeId = 999,
            code = "DELETED-CODE-001",
            type = "A",
            content = "卡密：DELETED-CODE-001",
            createdAt = 1_700_000_000_000L,
            status = DeliveryStatus.SHIPPED,
            shippedAt = 1_700_000_001_000L
        )
        val backup = BackupData(
            exportedAt = 1_700_000_002_000L,
            cardCodes = emptyList(),
            templates = emptyList(),
            deliveryRecords = listOf(orphan)
        )
        val first = repository.restoreBackup(backup, replaceExisting = false)
        assertEquals(1, first.recordsAdded)
        assertEquals(1, db.deliveryRecordDao().getAll().size)
        assertEquals("DELETED-CODE-001", db.deliveryRecordDao().getAll().single().code)

        // 重复合并同一备份不产生重复记录
        val second = repository.restoreBackup(backup, replaceExisting = false)
        assertEquals(0, second.recordsAdded)
        assertEquals(1, db.deliveryRecordDao().getAll().size)
    }

    @Test fun todayShippedCountOnlyCountsTodayShippedRecords() = runBlocking {
        val now = System.currentTimeMillis()
        val twoDaysAgo = now - 2 * 86_400_000L
        val oldCard = db.cardCodeDao().insert(CardCode(code = "OLD-SHIPPED", type = "A", status = CardStatus.SHIPPED))
        db.deliveryRecordDao().insert(
            DeliveryRecord(
                cardCodeId = oldCard,
                code = "OLD-SHIPPED",
                type = "A",
                content = "OLD-SHIPPED",
                createdAt = twoDaysAgo,
                status = DeliveryStatus.SHIPPED,
                shippedAt = twoDaysAgo
            )
        )
        repository.importCodes("A", "TODAY-1")
        assertEquals(0, repository.observeTodayShippedCount().first())
        repository.deliver("A", immediate = true)
        assertEquals(1, repository.observeTodayShippedCount().first())
        assertEquals(2, repository.observeShippedCount().first())
    }
}
