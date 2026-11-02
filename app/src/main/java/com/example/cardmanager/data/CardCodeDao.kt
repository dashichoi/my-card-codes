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

    @Query("SELECT code FROM card_codes")
    suspend fun allCodes(): List<String>

    @Query("SELECT * FROM card_codes ORDER BY id ASC")
    suspend fun getAll(): List<CardCode>

    @Query("SELECT * FROM card_codes WHERE type = :type ORDER BY id DESC")
    fun observeByType(type: String): Flow<List<CardCode>>

    @Query("SELECT * FROM card_codes WHERE type = :type AND status = 'UNUSED' ORDER BY id ASC LIMIT 1")
    suspend fun firstUnused(type: String): CardCode?

    @Query("SELECT * FROM card_codes WHERE type = :type AND status = 'UNUSED' ORDER BY id ASC LIMIT 1")
    fun observeFirstUnused(type: String): Flow<CardCode?>

    @Query("SELECT COUNT(*) FROM card_codes WHERE type = :type AND status = :status")
    fun observeCount(type: String, status: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM card_codes WHERE type = :type AND status = :status")
    suspend fun count(type: String, status: String): Int

    @Query("SELECT COUNT(*) FROM card_codes WHERE type = :type")
    fun observeTotal(type: String): Flow<Int>

    @Query("SELECT type, status, COUNT(*) AS count FROM card_codes GROUP BY type, status")
    fun observeCounts(): Flow<List<TypeStatusCount>>

    @Query("UPDATE card_codes SET status = :status, usedAt = :usedAt WHERE id = :id AND status = 'UNUSED'")
    suspend fun markGenerated(id: Long, status: String, usedAt: Long): Int

    @Query("UPDATE card_codes SET status = 'SHIPPED', shippedAt = :shippedAt WHERE id = :id")
    suspend fun markShipped(id: Long, shippedAt: Long): Int

    @Query("DELETE FROM card_codes WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM card_codes WHERE type = :type AND status = 'UNUSED'")
    suspend fun deleteUnused(type: String): Int

    @Query("DELETE FROM card_codes")
    suspend fun clearAll()
}
