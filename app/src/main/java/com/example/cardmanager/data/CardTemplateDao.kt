package com.example.cardmanager.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CardTemplateDao {

    @Query("SELECT * FROM card_templates")
    fun observeAll(): Flow<List<CardTemplate>>

    @Query("SELECT * FROM card_templates WHERE type = :type LIMIT 1")
    suspend fun get(type: String): CardTemplate?

    @Query("SELECT * FROM card_templates ORDER BY type ASC")
    suspend fun getAll(): List<CardTemplate>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(template: CardTemplate)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(template: CardTemplate)

    @Query("DELETE FROM card_templates")
    suspend fun clearAll()

    @Query("DELETE FROM card_templates WHERE type = :type")
    suspend fun deleteByType(type: String): Int
}
