package com.example.cardmanager.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.cardmanager.data.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 「累计发货」只统计已标记发货，待确认任务只进历史记录总数。 */
@RunWith(AndroidJUnit4::class)
class ShippedCountTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: CardRepository

    @Before fun setup() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java
        ).build()
        repository = CardRepository(db)
        repository.ensureDefaultTypes()
    }

    @After fun tearDown() = db.close()

    @Test fun pendingTaskCountsAsRecordButNotAsShipped() = runBlocking {
        repository.importCodes("A", "COUNT-1\nCOUNT-2")
        assertEquals("初始累计发货应为 0", 0, repository.observeShippedCount().first())
        assertEquals(0, repository.observeRecordCount().first())

        val taken = repository.deliver("A") as DeliverOutcome.Success
        assertEquals("取出只是待确认，不算累计发货", 0, repository.observeShippedCount().first())
        assertEquals("待确认任务计入历史记录总数", 1, repository.observeRecordCount().first())

        repository.markShipped(taken.record.id)
        assertEquals("标记发货后累计 +1", 1, repository.observeShippedCount().first())
        assertEquals(1, repository.observeRecordCount().first())

        // 再次取出但不标记：累计仍为 1
        repository.deliver("A")
        assertEquals(1, repository.observeShippedCount().first())
        assertEquals(2, repository.observeRecordCount().first())
    }
}
