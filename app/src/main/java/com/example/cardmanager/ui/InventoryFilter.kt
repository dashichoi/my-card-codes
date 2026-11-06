package com.example.cardmanager.ui

import com.example.cardmanager.data.CardCode
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.util.CardExpiry

/** Effective expiry is independent of the persisted delivery state. */
data class InventoryFilter(val query: String = "", val status: String = "", val expiry: String = "", val batch: String = "") {
    fun apply(cards: List<CardCode>, now: Long): List<CardCode> = cards.filter { card ->
        val expired = CardExpiry.isExpired(card.expiresAt, now)
        val effectiveStatus = if (card.status == CardStatus.UNUSED && expired) CardStatus.EXPIRED else card.status
        (batch.isEmpty() || (card.importBatchId ?: LEGACY_BATCH) == batch) &&
            card.code.contains(query.trim(), ignoreCase = true) &&
            (status.isEmpty() || status == effectiveStatus) && when (expiry) {
                "expired" -> expired
                "soon" -> !expired && CardExpiry.isSoon(card.expiresAt, now)
                "none" -> card.expiresAt == null
                "valid" -> !expired
                else -> true
            }
    }
    companion object { const val LEGACY_BATCH = "__legacy__" }
}
