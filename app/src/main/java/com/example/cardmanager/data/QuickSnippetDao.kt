package com.example.cardmanager.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface QuickSnippetDao {

    @Query("SELECT * FROM quick_snippets ORDER BY isPinned DESC, updatedAt DESC, id DESC")
    fun observeAll(): Flow<List<QuickSnippet>>

    @Query("SELECT * FROM quick_snippets ORDER BY isPinned DESC, updatedAt DESC, id DESC")
    suspend fun getAll(): List<QuickSnippet>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(snippet: QuickSnippet): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(snippets: List<QuickSnippet>): List<Long>

    @Query("UPDATE quick_snippets SET title = :title, content = :content, updatedAt = :updatedAt, imagesJson = :imagesJson WHERE id = :id")
    suspend fun updateContent(id: Long, title: String, content: String, updatedAt: Long, imagesJson: String = "[]"): Int

    @Query("UPDATE quick_snippets SET isPinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean): Int

    @Query("DELETE FROM quick_snippets WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("DELETE FROM quick_snippets")
    suspend fun clearAll()
}
