package com.example.cardmanager.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DeliveryRecordDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(record: DeliveryRecord): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(records: List<DeliveryRecord>): List<Long>

    @Query("SELECT * FROM delivery_records ORDER BY createdAt DESC")
    suspend fun getAll(): List<DeliveryRecord>

    @Query("SELECT * FROM delivery_records ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DeliveryRecord>>

    @Query("SELECT * FROM delivery_records WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): DeliveryRecord?

    @Query("SELECT * FROM delivery_records WHERE cardCodeId = :cardCodeId LIMIT 1")
    suspend fun findByCardId(cardCodeId: Long): DeliveryRecord?

    @Query("SELECT * FROM delivery_records WHERE type = :type ORDER BY createdAt DESC LIMIT 1")
    fun observeLatest(type: String): Flow<DeliveryRecord?>

    @Query("SELECT * FROM delivery_records WHERE type = :type AND status = 'PENDING' ORDER BY createdAt ASC, id ASC LIMIT 1")
    fun observePending(type: String): Flow<DeliveryRecord?>

    @Query("SELECT * FROM delivery_records WHERE type = :type AND status = 'PENDING' ORDER BY createdAt ASC, id ASC LIMIT 1")
    suspend fun firstPending(type: String): DeliveryRecord?

    @Query("SELECT COUNT(*) FROM delivery_records")
    fun observeCount(): Flow<Int>

    /** 累计发货只统计已标记发货的记录，待确认任务不算。 */
    @Query("SELECT COUNT(*) FROM delivery_records WHERE status = 'SHIPPED'")
    fun observeShippedCount(): Flow<Int>

    /** 今日发货数（按 createdAt/shippedAt 统计今日已发货记录）。 */
    @Query("SELECT COUNT(*) FROM delivery_records WHERE status = 'SHIPPED' AND COALESCE(shippedAt, createdAt) >= :sinceMillis")
    fun observeShippedCountSince(sinceMillis: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM delivery_records WHERE type = :type")
    suspend fun countByType(type: String): Int

    @Query("SELECT DISTINCT type FROM delivery_records")
    suspend fun distinctTypes(): List<String>

    @Query("SELECT MIN(cardCodeId) FROM delivery_records")
    suspend fun minCardCodeId(): Long?

    @Query(
        """
        SELECT * FROM delivery_records
        WHERE (:type IS NULL OR type = :type)
          AND (:query = '' OR code LIKE '%' || :query || '%' OR content LIKE '%' || :query || '%')
        ORDER BY createdAt DESC
        """
    )
    fun search(query: String, type: String?): Flow<List<DeliveryRecord>>

    @Query("UPDATE delivery_records SET status = 'SHIPPED', shippedAt = :shippedAt WHERE id = :id AND status = 'PENDING'")
    suspend fun markShipped(id: Long, shippedAt: Long): Int

    @Query("DELETE FROM delivery_records WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM delivery_records")
    suspend fun clearAll()
}
