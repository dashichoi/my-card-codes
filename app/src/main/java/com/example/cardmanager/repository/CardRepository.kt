package com.example.cardmanager.repository

import androidx.room.withTransaction
import com.example.cardmanager.data.AppDatabase
import com.example.cardmanager.data.CardCode
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.data.CardTemplate
import com.example.cardmanager.data.CardType
import com.example.cardmanager.data.CardTypeDefaults
import com.example.cardmanager.data.CardTypeEntity
import com.example.cardmanager.data.DeliveryRecord
import com.example.cardmanager.data.DeliveryStatus
import com.example.cardmanager.data.QuickSnippet
import com.example.cardmanager.data.TypeStatusCount
import com.example.cardmanager.util.BackupJson
import com.example.cardmanager.util.Defaults
import com.example.cardmanager.util.DemoData
import com.example.cardmanager.util.ImageStore
import com.example.cardmanager.util.ImageNames
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.example.cardmanager.util.ImportParser
import com.example.cardmanager.util.TemplateRenderer
import com.example.cardmanager.util.TemplatePolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import com.example.cardmanager.util.CardExpiry
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 所有写操作都收敛在这里。
 * 取卡、扣库存、写发货记录必须处于同一个事务中，任何一步失败整体回滚。
 */
class CardRepository(private val db: AppDatabase, private val imageStore: ImageStore? = null) {
    private val mediaMutex = Mutex()
    suspend fun <T> withMediaLock(block: suspend () -> T): T = mediaMutex.withLock { block() }
    private suspend fun cleanImages() {
        imageStore?.collectUnused(quickDao.getAll().flatMap { it.imageNames() }.toSet())
    }
    suspend fun collectUnusedImages() = mediaMutex.withLock { cleanImages() }

    private val codeDao = db.cardCodeDao()
    private val templateDao = db.cardTemplateDao()
    private val recordDao = db.deliveryRecordDao()
    private val quickDao = db.quickSnippetDao()
    private val typeDao = db.cardTypeDao()

    // ---------- 读 ----------

    fun observeTypes(): Flow<List<CardTypeEntity>> = observeActiveTypes()

    fun observeActiveTypes(): Flow<List<CardTypeEntity>> = typeDao.observeActive()

    fun observeAllTypes(): Flow<List<CardTypeEntity>> = typeDao.observeAll()

    suspend fun allTypes(): List<CardTypeEntity> = typeDao.getAll()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeCounts(): Flow<List<TypeStatusCount>> =
        codeDao.observeCounts().flatMapLatest { buckets ->
            val deadlines = buckets.asSequence()
                .filter { it.status == CardStatus.UNUSED && it.expiresAt != null }
                .map { it.expiresAt }
                .toList()
            CardExpiry.watchDeadlines(deadlines).map { now ->
                buckets.groupBy { bucket ->
                    val status = if (bucket.status == CardStatus.UNUSED && CardExpiry.isExpired(bucket.expiresAt, now))
                        CardStatus.EXPIRED else bucket.status
                    bucket.type to status
                }.map { (key, group) -> TypeStatusCount(key.first, key.second, group.sumOf { it.count }) }
            }
        }.distinctUntilChanged()

    fun observeCodes(type: String): Flow<List<CardCode>> = codeDao.observeByType(type)

    fun observeUnused(type: String): Flow<Int> = observeCounts().map { counts ->
        counts.firstOrNull { it.type == type && it.status == CardStatus.UNUSED }?.count ?: 0
    }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeAvailableCodes(type: String): Flow<List<CardCode>> =
        codeDao.observeUnusedCandidates(type).flatMapLatest { cards ->
            val deadlines = cards.mapNotNull { it.expiresAt }
            CardExpiry.watchDeadlines(deadlines).map { now ->
                cards.filter { !CardExpiry.isExpired(it.expiresAt, now) }
            }
        }.distinctUntilChanged()

    fun observeFirstUnused(type: String): Flow<CardCode?> =
        observeAvailableCodes(type).map { it.firstOrNull() }.distinctUntilChanged()

    fun observeTotal(type: String): Flow<Int> = codeDao.observeTotal(type)

    fun observeTemplates(): Flow<List<CardTemplate>> = templateDao.observeAll().map { rows ->
        val shared = rows.firstOrNull { it.type == TemplatePolicy.SHARED }
        rows.filter { it.type != TemplatePolicy.SHARED }.map { TemplatePolicy.resolve(it, shared) }
    }

    fun observeTemplateSettings(): Flow<List<CardTemplate>> = templateDao.observeAll()
    suspend fun rawTemplate(type: String): CardTemplate? = templateDao.get(type)

    fun observeRecordCount(): Flow<Int> = recordDao.observeCount()
    fun observeShippedCount(): Flow<Int> = recordDao.observeShippedCount()
    fun observeTodayShippedCount(zone: ZoneId = ZoneId.systemDefault()): Flow<Int> {
        val startOfToday = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
        return recordDao.observeShippedCountSince(startOfToday)
    }

    fun observePendingRecord(type: String): Flow<DeliveryRecord?> = recordDao.observePending(type)

    fun observeLatestRecord(type: String): Flow<DeliveryRecord?> = recordDao.observeLatest(type)

    fun observeRecords(query: String, type: String?): Flow<List<DeliveryRecord>> =
        recordDao.search(query.trim(), type)

    fun observeAllRecords(): Flow<List<DeliveryRecord>> = recordDao.observeAll()

    suspend fun templateFor(type: String): CardTemplate? = templateDao.get(type)?.let {
        TemplatePolicy.resolve(it, templateDao.get(TemplatePolicy.SHARED))
    }

    suspend fun allCodes(): List<String> = codeDao.allCodes()

    fun observeQuickSnippets(): Flow<List<QuickSnippet>> = quickDao.observeAll()

    // ---------- 类型管理 ----------

    /**
     * 首次启动时保证类型表非空，并把 1.1.0 存在 SharedPreferences 里的自定义名迁移进库。
     * 同时为每个类型补齐默认模板，不覆盖用户已改内容。
     */
    suspend fun ensureDefaultTypes(legacyName: (String) -> String? = { null }) {
        db.withTransaction {
            if (typeDao.count() == 0) {
                val now = System.currentTimeMillis()
                typeDao.insertIfMissing(
                    CardTypeEntity("A", legacyName("A") ?: "类型 A", 0, now)
                )
                typeDao.insertIfMissing(
                    CardTypeEntity("B", legacyName("B") ?: "类型 B", 1, now)
                )
            }
            typeDao.getAll().forEach { type ->
                val template = templateDao.get(type.key)
                if (template == null) {
                    templateDao.insertIfMissing(Defaults.template(type.key, type.name))
                } else if (Defaults.isDefaultName(template.name, type.key, type.name) &&
                    template.name != Defaults.templateName(type.name)) {
                    templateDao.upsert(template.copy(name = Defaults.templateName(type.name)))
                }
            }
        }
    }

    /** 新增类型，同时建一条默认模板。key 用时间戳生成，保证稳定不重复。 */
    suspend fun addType(name: String): CardTypeEntity = db.withTransaction {
        val key = generateTypeKey()
        val entity = CardTypeEntity(
            key = key,
            name = name.trim().ifBlank { "类型 $key" },
            sortOrder = (typeDao.maxSortOrder() ?: 0) + 1
        )
        typeDao.insertIfMissing(entity)
        val follow = templateDao.get(TemplatePolicy.SHARED) != null
        templateDao.insertIfMissing(Defaults.template(key, entity.name).copy(
            inheritContent = follow, inheritTutorial = follow, inheritDisclaimer = follow
        ))
        entity
    }

    suspend fun renameType(key: String, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        db.withTransaction {
            val oldType = typeDao.get(key) ?: return@withTransaction
            val template = templateDao.get(key)
            typeDao.rename(key, trimmed)
            if (template != null && Defaults.isDefaultName(template.name, key, oldType.name)) {
                templateDao.upsert(template.copy(
                    name = Defaults.templateName(trimmed), updatedAt = System.currentTimeMillis()
                ))
            }
        }
    }

    /** Add the requested samples as a separate type. Retrying never resets a card's shipping state. */
    suspend fun ensureDemoData(): String = db.withTransaction {
        for (code in DemoData.codes) {
            codeDao.findByCode(code)?.let { return@withTransaction it.type }
        }
        val key = generateTypeKey()
        typeDao.insertIfMissing(CardTypeEntity(
            key = key,
            name = DemoData.TYPE_NAME,
            sortOrder = (typeDao.maxSortOrder() ?: 0) + 1
        ))
        templateDao.insertIfMissing(DemoData.template(key))
        codeDao.insertAll(DemoData.codes.map { CardCode(code = it, type = key) })
        key
    }

    /** Archive only settled inventory. Names, templates and historical snapshots remain intact. */
    suspend fun archiveType(key: String): Boolean = db.withTransaction {
        val type = typeDao.get(key) ?: return@withTransaction false
        if (type.isArchived) return@withTransaction true
        if (typeDao.getAll().count { !it.isArchived } <= 1) return@withTransaction false
        if (codeDao.count(key, CardStatus.UNUSED) > 0 ||
            codeDao.count(key, CardStatus.GENERATED) > 0 || recordDao.firstPending(key) != null) {
            return@withTransaction false
        }
        typeDao.setArchived(key, true) > 0
    }

    suspend fun unarchiveType(key: String): Boolean = db.withTransaction {
        typeDao.setArchived(key, false) > 0
    }

    /** True deletion is restricted to empty types; referenced names may only be archived. */
    suspend fun deleteType(key: String): Boolean = db.withTransaction {
        val type = typeDao.get(key) ?: return@withTransaction false
        if (!type.isArchived && typeDao.getAll().count { !it.isArchived } <= 1) return@withTransaction false
        if (codeDao.countByType(key) > 0 || recordDao.countByType(key) > 0) return@withTransaction false
        templateDao.deleteByType(key)
        typeDao.delete(key) > 0
    }

    private suspend fun generateTypeKey(): String {
        val existing = typeDao.getAll().mapTo(HashSet()) { it.key }.apply {
            addAll(codeDao.distinctTypes())
            addAll(recordDao.distinctTypes())
        }
        var i = 1
        while (true) {
            val candidate = "T$i"
            if (candidate !in existing) return candidate
            i++
        }
    }

    // ---------- 模板 ----------

    suspend fun ensureDefaultTemplates() = ensureDefaultTypes()

    suspend fun followSharedTemplate(keys: List<String>) = db.withTransaction {
        val shared = requireNotNull(templateDao.get(TemplatePolicy.SHARED)) { "请先保存通用模板" }
        validateTemplate(shared)
        keys.forEach { key ->
            require(typeDao.get(key) != null) { "类型已删除，请重新选择" }
            val row = requireNotNull(templateDao.get(key))
            templateDao.upsert(row.copy(inheritContent = true, inheritTutorial = true,
                inheritDisclaimer = true, updatedAt = System.currentTimeMillis()))
        }
    }

    suspend fun saveTemplateSettings(template: CardTemplate) = db.withTransaction {
        val shared = templateDao.get(TemplatePolicy.SHARED)
        require(template.type == TemplatePolicy.SHARED || typeDao.get(template.type) != null) { "类型已删除，请重新选择" }
        require(template.type == TemplatePolicy.SHARED || shared != null ||
            !(template.inheritContent || template.inheritTutorial || template.inheritDisclaimer)) { "请先设置通用模板" }
        val effective = TemplatePolicy.resolve(template, shared)
        validateTemplate(effective)
        if (template.type == TemplatePolicy.SHARED) {
            templateDao.getAll().filter { it.type != TemplatePolicy.SHARED &&
                (it.inheritContent || it.inheritTutorial || it.inheritDisclaimer) }.forEach {
                try { validateTemplate(TemplatePolicy.resolve(it, template)) }
                catch (e: IllegalArgumentException) {
                    val name = typeDao.get(it.type)?.name ?: it.type
                    throw IllegalArgumentException("$name 的组合文案无法保留卡密，请调整正文或该类型的单独设置")
                }
            }
        }
        templateDao.upsert(template.copy(updatedAt = System.currentTimeMillis()))
    }

    private fun validateTemplate(template: CardTemplate) {
        require(template.content.isNotBlank()) { "文案内容不能为空" }
        require(TemplateRenderer.render(template, "PREVIEW-CODE").fullText.contains("PREVIEW-CODE")) {
            "正文须包含卡密变量，且卡密所在行不能被空变量删除"
        }
    }

    suspend fun saveTemplate(type: String, name: String, content: String, tutorialUrl: String, disclaimer: String) = db.withTransaction {
        templateDao.upsert(
            CardTemplate(
                type = type,
                name = name.trim().ifBlank { Defaults.templateName(typeDao.get(type)?.name ?: CardType.label(type)) },
                content = content,
                tutorialUrl = tutorialUrl.trim(),
                disclaimer = disclaimer.trim(),
                updatedAt = Instant.now().toEpochMilli()
            )
        )
    }

    // ---------- 快捷文案 ----------

    suspend fun saveQuickSnippet(id: Long?, title: String, content: String, imagesJson: String = "[]"): Long = mediaMutex.withLock {
        val now = System.currentTimeMillis()
        val trimmedTitle = title.trim()
        val result = if (id == null || id <= 0L) {
            quickDao.insert(
                QuickSnippet(
                    title = trimmedTitle,
                    content = content,
                    imagesJson = ImageNames.encode(ImageNames.decode(imagesJson)),
                    createdAt = now,
                    updatedAt = now
                )
            )
        } else {
            quickDao.updateContent(id, trimmedTitle, content, now, ImageNames.encode(ImageNames.decode(imagesJson)))
            id
        }
        cleanImages()
        result
    }

    suspend fun deleteQuickSnippet(id: Long): Boolean = mediaMutex.withLock {
        val deleted = quickDao.deleteById(id) > 0
        cleanImages()
        deleted
    }

    suspend fun setQuickSnippetPinned(id: Long, pinned: Boolean) = quickDao.setPinned(id, pinned)

    /** 写入示例快捷文案（首次启动用），已存在同名内容时跳过，避免重复堆积。 */
    suspend fun seedQuickSnippets(items: List<QuickSnippet>): Int {
        if (quickDao.getAll().isNotEmpty()) return 0
        return quickDao.insertAll(items).size
    }

    // ---------- 导入 / 删除 ----------

    suspend fun importCodes(type: String, raw: String, expiresAt: Long? = null): ImportOutcome {
        val parsed = ImportParser.parse(raw, expiresAt)
        if (parsed.codes.isEmpty()) {
            return ImportOutcome(0, 0, parsed.totalLines, parsed.blankLines)
        }
        return db.withTransaction {
            val now = System.currentTimeMillis()
            parsed.entries.firstOrNull { CardExpiry.isExpired(it.expiresAt, now) }?.let {
                throw IllegalArgumentException("第 ${it.lineNumber} 行：到期时间必须晚于现在，整批未导入")
            }
            require(typeDao.get(type)?.isArchived != true) { "该类型已归档，请先恢复类型" }
            val batchId = java.util.UUID.randomUUID().toString()
            val rowIds = codeDao.insertAll(parsed.entries.map {
                CardCode(code = it.code, type = type, expiresAt = it.expiresAt, importedAt = now, importBatchId = batchId)
            })
            val added = rowIds.count { it != -1L }
            ImportOutcome(
                added = added,
                duplicates = parsed.totalLines - added,
                totalLines = parsed.totalLines,
                blankLines = parsed.blankLines
            )
        }
    }

    suspend fun deleteCode(id: Long): Boolean = codeDao.deleteById(id) > 0

    suspend fun deleteUnused(type: String): Int = codeDao.deleteUnused(type, System.currentTimeMillis())

    suspend fun updateExpiry(id: Long, expiresAt: Long?): Boolean = codeDao.updateExpiry(id, expiresAt) > 0

    /** Only selected, persisted UNUSED cards are editable; expired UNUSED cards are included. */
    suspend fun bulkUpdateExpiry(type: String, ids: List<Long>, expiresAt: Long?): Int {
        if (ids.isEmpty()) return 0
        return db.withTransaction {
            val chunks = validateUnusedSelection(type, ids)
            require(!CardExpiry.isExpired(expiresAt)) { "到期时间必须晚于现在" }
            chunks.sumOf { chunk ->
                val changed = codeDao.bulkUpdateUnusedExpiry(type, chunk, expiresAt)
                require(changed == chunk.size) { "所选卡密状态已变化，请重新选择" }
                changed
            }
        }
    }

    /** Never touches delivery history or cards outside the complete validated selection. */
    suspend fun bulkDeleteCodes(type: String, ids: List<Long>): Int {
        if (ids.isEmpty()) return 0
        return db.withTransaction {
            val chunks = validateUnusedSelection(type, ids)
            chunks.sumOf { chunk ->
                val changed = codeDao.bulkDeleteUnused(type, chunk)
                require(changed == chunk.size) { "所选卡密状态已变化，请重新选择" }
                changed
            }
        }
    }

    /** Call inside the write transaction; validate every chunk before performing any changes. */
    private suspend fun validateUnusedSelection(type: String, ids: List<Long>): List<List<Long>> {
        // Stay below SQLite's older 999-bind limit, including the type and expiry bindings.
        val chunks = ids.distinct().chunked(900)
        chunks.forEach { chunk ->
            require(codeDao.countUnusedSelection(type, chunk) == chunk.size) {
                "所选卡密已删除或状态已变化，请重新选择当前类型中待取出的卡密"
            }
        }
        return chunks
    }

    // ---------- 发货 ----------

    suspend fun deliver(
        type: String,
        now: Long? = null,
        cardId: Long? = null,
        immediate: Boolean = false
    ): DeliverOutcome {
        return try {
            db.withTransaction {
                require(typeDao.get(type)?.isArchived != true) { "该类型已归档，请先恢复类型" }
                val pickedAt = now ?: System.currentTimeMillis()
                recordDao.firstPending(type)?.let { pending ->
                    require(cardId == null || cardId == pending.cardCodeId) {
                        "当前类型已有发送中的卡密，请先将其标记已发货，再取出所选卡密"
                    }
                    return@withTransaction DeliverOutcome.Success(pending, codeDao.countAvailable(type, pickedAt))
                }
                val requestedCard = cardId?.let { id ->
                    val selected = codeDao.findById(id)
                    require(selected != null && selected.type == type) { "所选卡密已删除或不属于当前类型，请重新选择" }
                    require(selected.status == CardStatus.UNUSED) { "所选卡密状态已变化，请重新选择" }
                    require(!CardExpiry.isExpired(selected.expiresAt, pickedAt)) { "所选卡密已到期，请重新选择" }
                    selected
                }
                val template = templateFor(type)
                    ?: return@withTransaction DeliverOutcome.NoTemplate
                val card = requestedCard ?: codeDao.firstUnused(type, pickedAt)
                    ?: return@withTransaction DeliverOutcome.NoStock

                val rendered = TemplateRenderer.render(template, card.code, pickedAt)
                require(rendered.fullText.contains(card.code)) { "模板必须包含卡密变量 {card_code}，且卡密所在行不能被空变量删除" }
                val commitAt = now ?: System.currentTimeMillis()
                val updated = if (immediate) {
                    codeDao.markShippedDirect(card.id, commitAt, commitAt)
                } else {
                    codeDao.markGenerated(card.id, CardStatus.GENERATED, commitAt)
                }
                if (updated != 1) {
                    // 抛异常触发事务回滚，避免「扣了库存却没记录」
                    error(if (CardExpiry.isExpired(card.expiresAt, commitAt)) "该卡密刚刚到期，请重试" else "库存状态已变化，请重试")
                }

                val record = DeliveryRecord(
                    cardCodeId = card.id,
                    code = card.code,
                    type = type,
                    content = rendered.fullText,
                    createdAt = pickedAt,
                    status = if (immediate) DeliveryStatus.SHIPPED else DeliveryStatus.PENDING,
                    shippedAt = if (immediate) commitAt else null
                )
                val recordId = recordDao.insert(record)
                if (recordId <= 0) {
                    error("写入发货记录失败，库存未变动")
                }
                val remaining = codeDao.countAvailable(type, commitAt)
                DeliverOutcome.Success(record.copy(id = recordId), remaining)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DeliverOutcome.Failed(e.message ?: "生成失败，库存未变动")
        }
    }

    private fun isPristineDefault(template: CardTemplate): Boolean {
        // 「出厂默认」只按内容判断，跟类型显示名无关——改名不应阻止合并覆盖默认模板
        val probe = Defaults.template(template.type, "")
        return template.type != TemplatePolicy.SHARED &&
            !template.inheritContent && !template.inheritTutorial && !template.inheritDisclaimer &&
            template.content == probe.content &&
            template.tutorialUrl == probe.tutorialUrl &&
            template.disclaimer == probe.disclaimer &&
            template.name.endsWith("模板")
    }

    suspend fun markShipped(recordId: Long, now: Long = System.currentTimeMillis()): Boolean {
        return db.withTransaction {
            val record = recordDao.findById(recordId) ?: return@withTransaction false
            if (record.status == DeliveryStatus.SHIPPED) return@withTransaction true
            recordDao.markShipped(recordId, now)
            codeDao.markShipped(record.cardCodeId, now)
            true
        }
    }

    /** Complete an existing sending card; never create or replace its delivery snapshot. */
    suspend fun markCardShipped(cardId: Long): Boolean = db.withTransaction {
        val card = codeDao.findById(cardId) ?: return@withTransaction false
        if (card.status != CardStatus.GENERATED) return@withTransaction false
        val record = recordDao.findByCardId(cardId) ?: return@withTransaction false
        if (record.status != DeliveryStatus.PENDING || record.type != card.type || record.code != card.code) {
            return@withTransaction false
        }
        // Expiry only limits taking UNUSED stock, not completing a card already being sent.
        val now = System.currentTimeMillis()
        check(recordDao.markShipped(record.id, now) == 1) { "发货记录状态已变化，请重试" }
        check(codeDao.markShipped(cardId, now) == 1) { "卡密状态已变化，请重试" }
        true
    }

    /** 撤回发货记录：同一事务内删除记录并把对应卡密放回待取出库存。 */
    suspend fun undoDelivery(recordId: Long, now: Long = System.currentTimeMillis()): UndoOutcome {
        return try {
            db.withTransaction {
                val record = recordDao.findById(recordId) ?: return@withTransaction UndoOutcome.NotFound
                val card = codeDao.findById(record.cardCodeId) ?: return@withTransaction UndoOutcome.CardDeleted
                if (card.status != CardStatus.SHIPPED && card.status != CardStatus.GENERATED) {
                    return@withTransaction UndoOutcome.Failed("该卡密已在待取出库存中")
                }
                check(codeDao.revertToUnused(card.id) == 1) { "卡密状态已变化，请重试" }
                check(recordDao.deleteById(record.id) == 1) { "发货记录状态已变化，请重试" }
                UndoOutcome.Success(card.code, CardExpiry.isExpired(card.expiresAt, now))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            UndoOutcome.Failed(e.message ?: "撤回失败，数据未变动")
        }
    }

    /** 从库存页按卡密 ID 撤回已发货或待确认状态，并清理关联发货记录。 */
    suspend fun undoCardDelivery(cardId: Long, now: Long = System.currentTimeMillis()): UndoOutcome {
        return try {
            db.withTransaction {
                val card = codeDao.findById(cardId) ?: return@withTransaction UndoOutcome.CardDeleted
                if (card.status != CardStatus.SHIPPED && card.status != CardStatus.GENERATED) {
                    return@withTransaction UndoOutcome.Failed("该卡密无需撤回")
                }
                check(codeDao.revertToUnused(card.id) == 1) { "卡密状态已变化，请重试" }
                recordDao.findByCardId(card.id)?.let { record ->
                    check(recordDao.deleteById(record.id) == 1) { "发货记录状态已变化，请重试" }
                }
                UndoOutcome.Success(card.code, CardExpiry.isExpired(card.expiresAt, now))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            UndoOutcome.Failed(e.message ?: "撤回失败，数据未变动")
        }
    }

    /**
     * 把备份里的类型写进类型表（已存在的 key 不覆盖本地改名）。
     * 旧备份没有 types 字段时，从卡密/模板/历史里推导出缺失类型，用默认名补齐。
     */
    private suspend fun restoreTypes(types: List<CardTypeEntity>) {
        val now = System.currentTimeMillis()
        types.forEach { typeDao.insertIfMissing(it.copy(createdAt = if (it.createdAt > 0) it.createdAt else now)) }
        // 从数据里推导缺失类型
        val known = typeDao.getAll().mapTo(HashSet()) { it.key }
        val derived = linkedSetOf<String>()
        codeDao.getAll().forEach { derived += it.type }
        templateDao.getAll().forEach { derived += it.type }
        recordDao.getAll().forEach { derived += it.type }
        var order = (typeDao.maxSortOrder() ?: 0)
        derived.filter { it.isNotBlank() && it != TemplatePolicy.SHARED && it !in known }.forEach { key ->
            order++
            typeDao.insertIfMissing(CardTypeEntity(key, CardTypeDefaults.name(key), order, now))
            if (templateDao.get(key) == null) {
                templateDao.insertIfMissing(Defaults.template(key, CardTypeDefaults.name(key)))
            }
        }
    }

    // ---------- 备份 ----------

    suspend fun exportBackup(now: Long = System.currentTimeMillis()): BackupData = db.withTransaction {
        BackupData(
            exportedAt = now,
            cardCodes = codeDao.getAll(),
            templates = templateDao.getAll(),
            deliveryRecords = recordDao.getAll(),
            quickSnippets = quickDao.getAll(),
            types = typeDao.getAll()
        )
    }

    /**
     * @param replaceExisting true = 清空本机数据后覆盖；false = 合并（保留本机数据，补齐缺失项）
     */
    suspend fun restoreBackup(data: BackupData, replaceExisting: Boolean): RestoreOutcome = mediaMutex.withLock {
        if (data.app != BackupJson.APP_ID) throw IllegalArgumentException("不是卡密管家的备份文件")

        val result = db.withTransaction {
            if (replaceExisting) {
                recordDao.clearAll()
                codeDao.clearAll()
                templateDao.clearAll()
                quickDao.clearAll()
                typeDao.clearAll()

                restoreTypes(data.types)
                val codeRows = codeDao.insertAll(data.cardCodes)
                val templatesAdded = data.templates.count { template ->
                    templateDao.insertIfMissing(template)
                    true
                }
                val recordRows = recordDao.insertAll(data.deliveryRecords)
                val snippetRows = quickDao.insertAll(data.quickSnippets)
                restoreTypes(emptyList())
                RestoreOutcome(
                    codesAdded = codeRows.count { it != -1L },
                    recordsAdded = recordRows.count { it != -1L },
                    templatesAdded = templatesAdded,
                    snippetsAdded = snippetRows.count { it != -1L }
                )
            } else {
                // 合并：先补齐缺失的类型，再按卡密内容对齐，避免 id 冲突
                restoreTypes(data.types)
                val idMap = mutableMapOf<Long, Long>()
                var codesAdded = 0
                data.cardCodes.forEach { backup ->
                    val insertedId = codeDao.insert(backup.copy(id = 0L))
                    val localId = if (insertedId > 0L) {
                        codesAdded++
                        insertedId
                    } else {
                        codeDao.findByCode(backup.code)?.id
                    }
                    if (localId != null) idMap[backup.id] = localId
                }

                var recordsAdded = 0
                val existingRecords = recordDao.getAll().mapTo(HashSet()) {
                    Triple(it.code, it.type, it.createdAt)
                }
                var nextOrphanCardId = minOf(recordDao.minCardCodeId() ?: 0L, 0L) - 1L
                data.deliveryRecords.forEach { backup ->
                    val localCardId = idMap[backup.cardCodeId]
                        ?: codeDao.findByCode(backup.code)?.id
                    if (localCardId != null) {
                        if (recordDao.findByCardId(localCardId) == null) {
                            val inserted = recordDao.insert(backup.copy(id = 0L, cardCodeId = localCardId))
                            if (inserted > 0L) {
                                recordsAdded++
                                existingRecords += Triple(backup.code, backup.type, backup.createdAt)
                            }
                        }
                    } else if (existingRecords.add(Triple(backup.code, backup.type, backup.createdAt))) {
                        // 原卡密已从库存删除但历史记录仍在：用不冲突的负 ID 保留这份发货快照
                        val inserted = recordDao.insert(backup.copy(id = 0L, cardCodeId = nextOrphanCardId))
                        if (inserted > 0L) {
                            nextOrphanCardId--
                            recordsAdded++
                        }
                    }
                }

                var templatesAdded = 0
                val sourceShared = data.templates.firstOrNull { it.type == TemplatePolicy.SHARED }
                val targetShared = templateDao.get(TemplatePolicy.SHARED) ?: sourceShared
                data.templates.forEach { backup ->
                    val local = templateDao.get(backup.type)
                    // 本机没有模板、或模板仍是出厂默认时，用备份里的模板覆盖；
                    // 用户已经改过的模板保持不动，避免「合并」把当前配置改回旧版本。
                    if (local == null || isPristineDefault(local)) {
                        templateDao.upsert(TemplatePolicy.forMerge(backup, sourceShared, targetShared))
                        templatesAdded++
                    }
                }

                val existingContents = quickDao.getAll().mapTo(HashSet()) { Triple(it.title, it.content, it.imagesJson) }
                var snippetsAdded = 0
                data.quickSnippets.forEach { backup ->
                    if (existingContents.add(Triple(backup.title, backup.content, backup.imagesJson))) {
                        val inserted = quickDao.insert(backup.copy(id = 0L))
                        if (inserted > 0L) snippetsAdded++
                    }
                }

                restoreTypes(emptyList())
                RestoreOutcome(
                    codesAdded = codesAdded,
                    recordsAdded = recordsAdded,
                    templatesAdded = templatesAdded,
                    snippetsAdded = snippetsAdded
                )
            }
        }
        cleanImages()
        result
    }
}
