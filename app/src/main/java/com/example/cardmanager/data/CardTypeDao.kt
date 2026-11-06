package com.example.cardmanager.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CardTypeDao {

    @Query("SELECT * FROM card_types ORDER BY sortOrder ASC, createdAt ASC")
    fun observeAll(): Flow<List<CardTypeEntity>>

    @Query("SELECT * FROM card_types WHERE isArchived = 0 ORDER BY sortOrder ASC, createdAt ASC")
    fun observeActive(): Flow<List<CardTypeEntity>>

    @Query("UPDATE card_types SET isArchived = :archived WHERE `key` = :key")
    suspend fun setArchived(key: String, archived: Boolean): Int

    @Query("SELECT * FROM card_types ORDER BY sortOrder ASC, createdAt ASC")
    suspend fun getAll(): List<CardTypeEntity>

    @Query("SELECT * FROM card_types WHERE `key` = :key LIMIT 1")
    suspend fun get(key: String): CardTypeEntity?

    @Query("SELECT COUNT(*) FROM card_types")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(type: CardTypeEntity): Long

    @Query("UPDATE card_types SET name = :name WHERE `key` = :key")
    suspend fun rename(key: String, name: String): Int

    @Query("DELETE FROM card_types WHERE `key` = :key")
    suspend fun delete(key: String): Int

    @Query("SELECT MAX(sortOrder) FROM card_types")
    suspend fun maxSortOrder(): Int?

    @Query("DELETE FROM card_types")
    suspend fun clearAll()
}
