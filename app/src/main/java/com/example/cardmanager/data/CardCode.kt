package com.example.cardmanager.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** 卡密类型：A / B，两种类型完全独立。 */
object CardType {
    const val A = "A"
    const val B = "B"
    val ALL = listOf(A, B)

    fun label(type: String): String = "类型 $type"

    fun from(value: String?): String = if (value == B) B else A
}

/** 卡密状态：待使用 → 已生成（待发货）→ 已发货。 */
object CardStatus {
    const val UNUSED = "UNUSED"
    const val GENERATED = "GENERATED"
    const val SHIPPED = "SHIPPED"

    fun label(status: String): String = when (status) {
        UNUSED -> "待使用"
        GENERATED -> "已生成"
        SHIPPED -> "已发货"
        else -> status
    }
}

@Entity(
    tableName = "card_codes",
    indices = [
        Index(value = ["code"], unique = true),
        Index(value = ["type", "status"])
    ]
)
data class CardCode(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val code: String,
    val type: String,
    val status: String = CardStatus.UNUSED,
    val importedAt: Long = System.currentTimeMillis(),
    val usedAt: Long? = null,
    val shippedAt: Long? = null
)

/** 分组统计投影，不是表。 */
data class TypeStatusCount(
    val type: String,
    val status: String,
    val count: Int
)
