package com.example.cardmanager.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** 默认卡密类型。实际类型列表存在 card_types 表里，可增删；这里只是出厂值。 */
object CardType {
    const val A = "A"
    const val B = "B"
    val DEFAULTS = listOf(A, B)

    fun label(type: String): String = "类型 $type"
}

/** 推导缺失类型时的默认显示名。 */
object CardTypeDefaults {
    fun name(key: String): String = when (key) {
        CardType.A -> "类型 A"
        CardType.B -> "类型 B"
        else -> "类型 $key"
    }
}

/** 卡密状态：待取出 → 发送中（已预留）→ 已出库。存储值保持兼容。 */
object CardStatus {
    const val EXPIRED = "EXPIRED" // Display/count projection only; never persisted.
    const val UNUSED = "UNUSED"
    const val GENERATED = "GENERATED"
    const val SHIPPED = "SHIPPED"

    fun label(status: String): String = when (status) {
        UNUSED -> "待取出"
        GENERATED -> "待确认发货"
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
    val shippedAt: Long? = null,
    val expiresAt: Long? = null,
    val importBatchId: String? = null
)

/** 分组统计投影，不是表。 */
data class TypeStatusCount(
    val type: String,
    val status: String,
    val count: Int,
    val expiresAt: Long? = null
)
