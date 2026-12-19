package com.example.cardmanager.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CardCodeDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(cards: List<CardCode>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(card: CardCode): Long

    @Query("SELECT * FROM card_codes WHERE code = :code LIMIT 1")
    suspend fun findByCode(code: String): CardCode?

    @Query("SELECT * FROM card_codes WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): CardCode?

    @Query("SELECT code FROM card_codes")
    suspend fun allCodes(): List<String>

    @Query("SELECT * FROM card_codes ORDER BY id ASC")
    suspend fun getAll(): List<CardCode>

    @Query("SELECT * FROM card_codes WHERE type = :type ORDER BY id DESC")
    fun observeByType(type: String): Flow<List<CardCode>>

    @Query("SELECT * FROM card_codes WHERE type = :type AND status = 'UNUSED' AND (expiresAt IS NULL OR expiresAt > :now) ORDER BY expiresAt IS NULL ASC, expiresAt ASC, importedAt ASC, id ASC LIMIT 1")
    suspend fun firstUnused(type: String, now: Long): CardCode?

    @Query("SELECT * FROM card_codes WHERE type = :type AND status = 'UNUSED' ORDER BY expiresAt IS NULL ASC, expiresAt ASC, importedAt ASC, id ASC")
    fun observeUnusedCandidates(type: String): Flow<List<CardCode>>

    @Query("SELECT COUNT(*) FROM card_codes WHERE type = :type AND status = 'UNUSED' AND (expiresAt IS NULL OR expiresAt > :now)")
    suspend fun countAvailable(type: String, now: Long): Int

    @Query("UPDATE card_codes SET expiresAt = :expiresAt WHERE id = :id")
    suspend fun updateExpiry(id: Long, expiresAt: Long?): Int

    @Query("SELECT COUNT(*) FROM card_codes WHERE type = :type AND status = 'UNUSED' AND id IN (:ids)")
    suspend fun countUnusedSelection(type: String, ids: List<Long>): Int

    @Query("UPDATE card_codes SET expiresAt = :expiresAt WHERE type = :type AND status = 'UNUSED' AND id IN (:ids)")
    suspend fun bulkUpdateUnusedExpiry(type: String, ids: List<Long>, expiresAt: Long?): Int

    @Query("DELETE FROM card_codes WHERE type = :type AND status = 'UNUSED' AND id IN (:ids)")
    suspend fun bulkDeleteUnused(type: String, ids: List<Long>): Int

    @Query("SELECT COUNT(*) FROM card_codes WHERE type = :type AND status = :status")
    fun observeCount(type: String, status: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM card_codes WHERE type = :type AND status = :status")
    suspend fun count(type: String, status: String): Int

    @Query("SELECT COUNT(*) FROM card_codes WHERE type = :type")
    fun observeTotal(type: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM card_codes WHERE type = :type")
    suspend fun countByType(type: String): Int

    @Query("SELECT DISTINCT type FROM card_codes")
    suspend fun distinctTypes(): List<String>

    @Query("SELECT type, status, COUNT(*) AS count, CASE WHEN status = 'UNUSED' THEN expiresAt ELSE NULL END AS expiresAt FROM card_codes GROUP BY type, status, CASE WHEN status = 'UNUSED' THEN expiresAt ELSE NULL END")
    fun observeCounts(): Flow<List<TypeStatusCount>>

    @Query("UPDATE card_codes SET status = :status, usedAt = :usedAt WHERE id = :id AND status = 'UNUSED' AND (expiresAt IS NULL OR expiresAt > :usedAt)")
    suspend fun markGenerated(id: Long, status: String, usedAt: Long): Int

    @Query("UPDATE card_codes SET status = 'SHIPPED', usedAt = :usedAt, shippedAt = :shippedAt WHERE id = :id AND status = 'UNUSED' AND (expiresAt IS NULL OR expiresAt > :usedAt)")
    suspend fun markShippedDirect(id: Long, usedAt: Long, shippedAt: Long): Int

    @Query("UPDATE card_codes SET status = 'SHIPPED', shippedAt = :shippedAt WHERE id = :id")
    suspend fun markShipped(id: Long, shippedAt: Long): Int

    @Query("UPDATE card_codes SET status = 'UNUSED', usedAt = NULL, shippedAt = NULL WHERE id = :id AND status IN ('GENERATED', 'SHIPPED')")
    suspend fun revertToUnused(id: Long): Int

    @Query("DELETE FROM card_codes WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM card_codes WHERE type = :type AND status = 'UNUSED' AND (expiresAt IS NULL OR expiresAt > :now)")
    suspend fun deleteUnused(type: String, now: Long): Int

    @Query("DELETE FROM card_codes")
    suspend fun clearAll()
}
