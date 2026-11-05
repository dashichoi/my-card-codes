package com.example.cardmanager.util

import com.example.cardmanager.data.CardCode
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.data.CardTemplate
import com.example.cardmanager.data.CardTypeEntity
import com.example.cardmanager.data.DeliveryRecord
import com.example.cardmanager.data.DeliveryStatus
import com.example.cardmanager.data.QuickSnippet
import com.example.cardmanager.repository.BackupData
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser

/**
 * 备份文件的 JSON 编解码，带基本校验，避免导入错误文件把库弄脏。
 * 用宽松字段读取，兼容 v2（无 types）与字段缺失的旧备份。
 */
object BackupJson {

    const val APP_ID = "cardmanager"
    const val VERSION = 6

    private val gson: Gson = GsonBuilder()
        .setPrettyPrinting()
        .disableHtmlEscaping()
        .create()

    fun encode(data: BackupData): String = gson.toJson(data)

    fun decode(json: String): BackupData {
        val root = try {
            JsonParser.parseString(json).asJsonObject
        } catch (e: Exception) {
            throw IllegalArgumentException("备份文件不是有效的 JSON")
        } ?: throw IllegalArgumentException("备份文件为空")

        if (root.get("app")?.asString != APP_ID) throw IllegalArgumentException("不是卡密管家的备份文件")
        val version = root.get("version")?.asInt ?: 0
        if (version > VERSION) throw IllegalArgumentException("备份文件版本过高，请先升级 App")
        val exportedAt = root.get("exportedAt")?.asLong ?: System.currentTimeMillis()

        // 类型：优先读 types 字段；旧备份没有则从数据推导
        val types: List<CardTypeEntity> = root.getAsJsonArray("types")?.let { arr ->
            arr.mapNotNull { el ->
                val o = runCatching { el.asJsonObject }.getOrNull() ?: return@mapNotNull null
                val key = o.str("key").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                CardTypeEntity(
                    key = key,
                    name = o.str("name").ifBlank { "类型 $key" },
                    sortOrder = o.get("sortOrder")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0,
                    createdAt = o.get("createdAt")?.takeIf { it.isJsonPrimitive }?.asLong
                        ?.takeIf { it > 0 } ?: System.currentTimeMillis()
                )
            }
        }.orEmpty().ifEmpty {
            val keys = linkedSetOf<String>()
            root.arr("cardCodes")?.forEach { el -> keys += strOf(el, "type") }
            root.arr("templates")?.forEach { el -> keys += strOf(el, "type") }
            root.arr("deliveryRecords")?.forEach { el -> keys += strOf(el, "type") }
            if (keys.none { it.isNotBlank() }) keys += listOf("A", "B")
            val now = System.currentTimeMillis()
            keys.filter { it.isNotBlank() && it != TemplatePolicy.SHARED }.mapIndexed { i, key -> CardTypeEntity(key, "类型 $key", i, now) }
        }
        val knownKeys = types.mapTo(HashSet()) { it.key }
        val fallbackKey = types.firstOrNull()?.key ?: "A"

        fun typeOf(el: com.google.gson.JsonElement): String {
            val key = strOf(el, "type").trim()
            return when {
                key.isEmpty() -> fallbackKey
                knownKeys.isEmpty() || key in knownKeys -> key
                else -> fallbackKey
            }
        }

        val codes = root.arr("cardCodes")?.mapNotNull { el ->
            val o = runCatching { el.asJsonObject }.getOrNull() ?: return@mapNotNull null
            val code = o.str("code").trim()
            if (code.isEmpty()) return@mapNotNull null
            CardCode(
                id = o.long("id"),
                code = code,
                type = typeOf(el),
                status = when (o.str("status")) {
                    CardStatus.GENERATED, CardStatus.SHIPPED -> o.str("status")
                    else -> CardStatus.UNUSED
                },
                importedAt = o.long("importedAt").takeIf { it > 0 } ?: System.currentTimeMillis(),
                usedAt = o.longOrNull("usedAt"),
                shippedAt = o.longOrNull("shippedAt"),
                expiresAt = o.longOrNull("expiresAt")
            )
        }.orEmpty()

        val templates = root.arr("templates")?.mapNotNull { el ->
            val o = runCatching { el.asJsonObject }.getOrNull() ?: return@mapNotNull null
            val content = o.str("content")
            if (content.isBlank() && o.get("inheritContent")?.asBoolean != true) return@mapNotNull null
            CardTemplate(
                type = if (o.str("type") == TemplatePolicy.SHARED) TemplatePolicy.SHARED else typeOf(el),
                name = o.str("name"),
                content = content,
                tutorialUrl = o.str("tutorialUrl"),
                disclaimer = o.str("disclaimer"),
                updatedAt = o.long("updatedAt").takeIf { it > 0 } ?: System.currentTimeMillis(),
                inheritContent = o.get("inheritContent")?.asBoolean ?: false,
                inheritTutorial = o.get("inheritTutorial")?.asBoolean ?: false,
                inheritDisclaimer = o.get("inheritDisclaimer")?.asBoolean ?: false
            )
        }.orEmpty()

        val records = root.arr("deliveryRecords")?.mapNotNull { el ->
            val o = runCatching { el.asJsonObject }.getOrNull() ?: return@mapNotNull null
            val code = o.str("code").trim()
            val content = o.str("content")
            if (code.isEmpty() || content.isBlank()) return@mapNotNull null
            DeliveryRecord(
                id = o.long("id"),
                cardCodeId = o.long("cardCodeId"),
                code = code,
                type = typeOf(el),
                content = content,
                createdAt = o.long("createdAt").takeIf { it > 0 } ?: System.currentTimeMillis(),
                status = if (o.str("status") == DeliveryStatus.SHIPPED) DeliveryStatus.SHIPPED else DeliveryStatus.PENDING,
                shippedAt = o.longOrNull("shippedAt")
            )
        }.orEmpty()

        val snippets = root.arr("quickSnippets")?.mapNotNull { el ->
            val o = runCatching { el.asJsonObject }.getOrNull() ?: return@mapNotNull null
            val content = o.str("content")
            val imagesJson = ImageNames.encode(ImageNames.decode(o.str("imagesJson").ifBlank { "[]" }))
            if (content.isBlank() && ImageNames.decode(imagesJson).isEmpty()) return@mapNotNull null
            QuickSnippet(
                id = o.long("id"),
                title = o.str("title"),
                content = content,
                imagesJson = imagesJson,
                isPinned = o.get("isPinned")?.takeIf { it.isJsonPrimitive }?.asBoolean ?: false,
                createdAt = o.long("createdAt").takeIf { it > 0 } ?: System.currentTimeMillis(),
                updatedAt = o.long("updatedAt").takeIf { it > 0 } ?: System.currentTimeMillis()
            )
        }.orEmpty()

        return BackupData(
            app = APP_ID,
            version = version.coerceAtLeast(1),
            exportedAt = exportedAt,
            cardCodes = codes,
            templates = templates,
            deliveryRecords = records,
            quickSnippets = snippets,
            types = types
        )
    }

    // ---------- 宽松字段读取 ----------

    private fun com.google.gson.JsonObject.arr(name: String) =
        getAsJsonArray(name)?.takeIf { it.isJsonArray }

    private fun com.google.gson.JsonObject.str(name: String): String =
        get(name)?.takeIf { it.isJsonPrimitive && !it.isJsonNull }?.asString.orEmpty()

    private fun com.google.gson.JsonObject.long(name: String): Long =
        get(name)?.takeIf { it.isJsonPrimitive && !it.isJsonNull }?.asLong ?: 0L

    private fun com.google.gson.JsonObject.longOrNull(name: String): Long? =
        get(name)?.takeIf { it.isJsonPrimitive && !it.isJsonNull }?.asLong

    private fun strOf(el: com.google.gson.JsonElement, name: String): String =
        runCatching { el.asJsonObject.str(name) }.getOrDefault("")
}
