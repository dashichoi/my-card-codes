package com.example.cardmanager.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.data.AppDatabase
import com.example.cardmanager.data.CardCode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExpiryPriorityTest {
    @Test fun previewChoicesAndTransactionUseEarliestExpiryBeforeUnlimited() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java).build()
        try {
            val repo = CardRepository(db)
            repo.ensureDefaultTypes()
            val now = System.currentTimeMillis()
            db.cardCodeDao().insertAll(listOf(
                CardCode(code="QA-UNLIMITED", type="A", importedAt=1),
                CardCode(code="QA-LATER", type="A", importedAt=2, expiresAt=now+600_000),
                CardCode(code="QA-SOON-NEW", type="A", importedAt=4, expiresAt=now+300_000),
                CardCode(code="QA-SOON-OLD", type="A", importedAt=3, expiresAt=now+300_000),
                CardCode(code="QA-EXPIRED", type="A", expiresAt=now-1)
            ))
            assertEquals(listOf("QA-SOON-OLD","QA-SOON-NEW","QA-LATER","QA-UNLIMITED"),
                repo.observeAvailableCodes("A").first().map { it.code })
            assertEquals("QA-SOON-OLD", repo.observeFirstUnused("A").first()!!.code)
            val result = repo.deliver("A") as DeliverOutcome.Success
            assertEquals("QA-SOON-OLD", result.record.code)
            assertEquals(result.record, (repo.deliver("A") as DeliverOutcome.Success).record)
        } finally { db.close() }
    }
}
