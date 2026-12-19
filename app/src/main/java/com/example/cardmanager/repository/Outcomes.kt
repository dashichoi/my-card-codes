package com.example.cardmanager.repository

import com.example.cardmanager.data.CardCode
import com.example.cardmanager.data.CardTemplate
import com.example.cardmanager.data.CardTypeEntity
import com.example.cardmanager.data.DeliveryRecord
import com.example.cardmanager.data.QuickSnippet

/** 批量导入结果：用于弹窗与 Snackbar 的文案。 */
data class ImportOutcome(
    val added: Int,
    val duplicates: Int,
    val totalLines: Int,
    val blankLines: Int
)

sealed interface DeliverOutcome {
    data class Success(val record: DeliveryRecord, val remaining: Int) : DeliverOutcome
    data object NoStock : DeliverOutcome
    data object NoTemplate : DeliverOutcome
    data class Failed(val message: String) : DeliverOutcome
}

sealed interface UndoOutcome {
    data class Success(val code: String, val expired: Boolean) : UndoOutcome
    data object NotFound : UndoOutcome
    data object CardDeleted : UndoOutcome
    data class Failed(val message: String) : UndoOutcome
}

/** 备份文件结构；字段名即 JSON 键，改动需要升 version。 */
data class BackupData(
    val app: String = "cardmanager",
    val version: Int = com.example.cardmanager.util.BackupJson.VERSION,
    val exportedAt: Long,
    val cardCodes: List<CardCode>,
    val templates: List<CardTemplate>,
    val deliveryRecords: List<DeliveryRecord>,
    val quickSnippets: List<QuickSnippet> = emptyList(),
    val types: List<CardTypeEntity> = emptyList()
)

data class RestoreOutcome(
    val codesAdded: Int,
    val recordsAdded: Int,
    val templatesAdded: Int,
    val snippetsAdded: Int = 0
)
