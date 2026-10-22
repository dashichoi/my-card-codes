package com.example.cardmanager.util

import com.example.cardmanager.data.CardCode
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.data.CardTemplate
import com.example.cardmanager.data.CardType
import com.example.cardmanager.data.DeliveryRecord
import com.example.cardmanager.data.DeliveryStatus
import com.example.cardmanager.data.QuickSnippet
import com.example.cardmanager.repository.BackupData
import com.google.gson.Gson
import com.google.gson.GsonBuilder

/** 备份文件的 JSON 编解码，带基本校验，避免导入错误文件把库弄脏。 */
object BackupJson {

    const val APP_ID = "cardmanager"
    const val VERSION = 2

    private val gson: Gson = GsonBuilder()
        .setPrettyPrinting()
        .disableHtmlEscaping()
        .create()

    fun encode(data: BackupData): String = gson.toJson(data)

    fun decode(json: String): BackupData {
        val raw = try {
            gson.fromJson(json, BackupEnvelope::class.java)
        } catch (e: Exception) {
            throw IllegalArgumentException("备份文件不是有效的 JSON")
        } ?: throw IllegalArgumentException("备份文件为空")

        if (raw.app != APP_ID) throw IllegalArgumentException("不是卡密管家的备份文件")
        val version = raw.version ?: 0
        if (version > VERSION) throw IllegalArgumentException("备份文件版本过高，请先升级 App")

        val codes = raw.cardCodes.orEmpty()
            .filter { !it.code.isNullOrBlank() }
            .map {
                it.copy(
                    id = it.id,
                    code = it.code.trim(),
                    type = CardType.from(it.type),
                    status = normalizeStatus(it.status),
                    importedAt = it.importedAt.takeIf { t -> t > 0 } ?: System.currentTimeMillis()
                )
            }

        val templates = raw.templates.orEmpty()
            .filter { it.type in CardType.ALL && !it.content.isNullOrBlank() }
            .map {
                it.copy(
                    type = CardType.from(it.type),
                    name = it.name.orEmpty().ifBlank { CardType.label(it.type) + " 模板" },
                    tutorialUrl = it.tutorialUrl.orEmpty(),
                    disclaimer = it.disclaimer.orEmpty()
                )
            }

        val records = raw.deliveryRecords.orEmpty()
            .filter { !it.code.isNullOrBlank() && !it.content.isNullOrBlank() }
            .map {
                it.copy(
                    id = it.id,
                    code = it.code.trim(),
                    type = CardType.from(it.type),
                    status = if (it.status == DeliveryStatus.SHIPPED) DeliveryStatus.SHIPPED else DeliveryStatus.PENDING,
                    createdAt = it.createdAt.takeIf { t -> t > 0 } ?: System.currentTimeMillis()
                )
            }

        val snippets = raw.quickSnippets.orEmpty()
            .filter { !it.content.isNullOrBlank() }
            .map {
                it.copy(
                    id = it.id,
                    title = it.title.orEmpty(),
                    createdAt = it.createdAt.takeIf { t -> t > 0 } ?: System.currentTimeMillis(),
                    updatedAt = it.updatedAt.takeIf { t -> t > 0 } ?: System.currentTimeMillis()
                )
            }

        return BackupData(
            app = APP_ID,
            version = version.coerceAtLeast(1),
            exportedAt = raw.exportedAt ?: System.currentTimeMillis(),
            cardCodes = codes,
            templates = templates,
            deliveryRecords = records,
            quickSnippets = snippets
        )
    }

    private fun normalizeStatus(status: String?): String = when (status) {
        CardStatus.GENERATED, CardStatus.SHIPPED -> status
        else -> CardStatus.UNUSED
    }

    private data class BackupEnvelope(
        val app: String? = null,
        val version: Int? = null,
        val exportedAt: Long? = null,
        val cardCodes: List<CardCode>? = null,
        val templates: List<CardTemplate>? = null,
        val deliveryRecords: List<DeliveryRecord>? = null,
        val quickSnippets: List<QuickSnippet>? = null
    )
}
