package com.example.cardmanager.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object DeliveryStatus {
    const val PENDING = "PENDING"
    const val SHIPPED = "SHIPPED"

    fun label(status: String): String = if (status == SHIPPED) "已发货" else "待确认发货"
}

/**
 * 发货记录。content 是生成当时的完整文案快照：
 * 之后修改模板不会影响这里已经保存的内容。
 *
 * cardCodeId 上建唯一索引，保证一张卡密最多只有一条发货记录。
 */
@Entity(
    tableName = "delivery_records",
    indices = [
        Index(value = ["cardCodeId"], unique = true),
        Index(value = ["type", "createdAt"])
    ]
)
data class DeliveryRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val cardCodeId: Long,
    val code: String,
    val type: String,
    val content: String,
    val createdAt: Long,
    val status: String = DeliveryStatus.PENDING,
    val shippedAt: Long? = null
)
