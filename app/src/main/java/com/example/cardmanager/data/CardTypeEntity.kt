package com.example.cardmanager.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 卡密类型（群居，可增删）。
 * key 是稳定内部标识（A、B、T1…），卡密/历史/模板都引用它；
 * name 是显示名，随时可改，不影响已有数据。
 */
@Entity(tableName = "card_types")
data class CardTypeEntity(
    @PrimaryKey val key: String,
    val name: String,
    val sortOrder: Int,
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "0") val isArchived: Boolean = false
)
