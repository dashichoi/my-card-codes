package com.example.cardmanager.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 每种类型的发货模板。type 同时是主键，因此 A、B 各只有一条。
 * 模板里的变量由 TemplateRenderer 负责替换。
 */
@Entity(tableName = "card_templates")
data class CardTemplate(
    @PrimaryKey val type: String,
    val name: String,
    val content: String,
    val tutorialUrl: String,
    val disclaimer: String,
    val updatedAt: Long,
    @androidx.room.ColumnInfo(defaultValue = "0") val inheritContent: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "0") val inheritTutorial: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "0") val inheritDisclaimer: Boolean = false
)
