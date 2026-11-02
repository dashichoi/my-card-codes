package com.example.cardmanager.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.ColumnInfo
import com.example.cardmanager.util.ImageNames

/**
 * 快捷复制文案。标题可空，列表里为空时用正文首行代替。
 * 编辑时自动保存，updatedAt 用于排序。
 */
@Entity(tableName = "quick_snippets")
data class QuickSnippet(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String = "",
    val content: String,
    val createdAt: Long,
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "'[]'") val imagesJson: String = "[]",
    @ColumnInfo(defaultValue = "0") val isPinned: Boolean = false
) {
    fun imageNames(): List<String> = ImageNames.decode(imagesJson)
    fun displayTitle(): String =
        title.ifBlank {
            content.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() }
                .orEmpty()
                .take(28)
                .ifBlank { if (imageNames().isNotEmpty()) "图片 · ${imageNames().size} 张" else "未命名文案" }
        }
}
