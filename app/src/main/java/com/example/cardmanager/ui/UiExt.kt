package com.example.cardmanager.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.R
import com.example.cardmanager.data.CardCode
import com.example.cardmanager.data.CardType
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.data.DeliveryRecord
import com.example.cardmanager.data.DeliveryStatus

/** 类型的显示名（可在「模板 → 类型名称」里自定义）。 */
fun Context.typeName(type: String): String =
    (applicationContext as? CardManagerApp)?.prefs?.typeName(type) ?: CardType.label(type)

fun Context.copyToClipboard(label: String, text: String) {
    val manager = getSystemService(ClipboardManager::class.java)
    manager.setPrimaryClip(ClipData.newPlainText(label, text))
}

/** 状态胶囊统一在这里上色，避免各页面颜色不一致。 */
object StatusStyles {

    fun cardStatus(pill: TextView, status: String) {
        val (text, bg, fg) = when (status) {
            CardStatus.UNUSED -> Triple(
                CardStatus.label(status), R.color.status_unused_bg, R.color.status_unused_text
            )
            CardStatus.GENERATED -> Triple(
                CardStatus.label(status), R.color.status_generated_bg, R.color.status_generated_text
            )
            else -> Triple(
                CardStatus.label(status), R.color.status_shipped_bg, R.color.status_shipped_text
            )
        }
        pill.text = text
        pill.backgroundTintList = ContextCompat.getColorStateList(pill.context, bg)
        pill.setTextColor(ContextCompat.getColor(pill.context, fg))
    }

    fun recordStatus(pill: TextView, status: String) {
        val bg = if (status == DeliveryStatus.SHIPPED) R.color.status_shipped_bg else R.color.status_generated_bg
        val fg = if (status == DeliveryStatus.SHIPPED) R.color.status_shipped_text else R.color.status_generated_text
        pill.text = DeliveryStatus.label(status)
        pill.backgroundTintList = ContextCompat.getColorStateList(pill.context, bg)
        pill.setTextColor(ContextCompat.getColor(pill.context, fg))
    }

    fun typeBadge(badge: TextView, type: String) {
        badge.text = type
        badge.backgroundTintList = ContextCompat.getColorStateList(
            badge.context,
            if (type == "B") R.color.indigo else R.color.brand
        )
        badge.setTextColor(ContextCompat.getColor(badge.context, R.color.white))
    }
}

fun CardCode.statusTimeLabel(): String {
    val time = shippedAt ?: usedAt ?: importedAt
    return com.example.cardmanager.util.Formatters.friendlyTime(time)
}

fun DeliveryRecord.snippet(): String = content.lineSequence()
    .firstOrNull { it.isNotBlank() }
    .orEmpty()
    .take(60)
