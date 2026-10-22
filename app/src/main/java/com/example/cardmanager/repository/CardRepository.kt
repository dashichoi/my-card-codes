package com.example.cardmanager.repository

import androidx.room.withTransaction
import com.example.cardmanager.data.AppDatabase
import com.example.cardmanager.data.CardCode
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.data.CardTemplate
import com.example.cardmanager.data.CardType
import com.example.cardmanager.data.DeliveryRecord
import com.example.cardmanager.data.DeliveryStatus
import com.example.cardmanager.data.QuickSnippet
import com.example.cardmanager.data.TypeStatusCount
import com.example.cardmanager.util.BackupJson
import com.example.cardmanager.util.Defaults
import com.example.cardmanager.util.ImportParser
import com.example.cardmanager.util.TemplateRenderer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import java.time.Instant

/**
 * 所有写操作都收敛在这里。
 * 取卡、扣库存、写发货记录必须处于同一个事务中，任何一步失败整体回滚。
 */
class CardRepository(private val db: AppDatabase) {

    private val codeDao = db.cardCodeDao()
    private val templateDao = db.cardTemplateDao()
    private val recordDao = db.deliveryRecordDao()
    private val quickDao = db.quickSnippetDao()

    // ---------- 读 ----------

    fun observeCounts(): Flow<List<TypeStatusCount>> = codeDao.observeCounts()

    fun observeCodes(type: String): Flow<List<CardCode>> = codeDao.observeByType(type)

    fun observeUnused(type: String): Flow<Int> = codeDao.observeCount(type, CardStatus.UNUSED)

    fun observeTotal(type: String): Flow<Int> = codeDao.observeTotal(type)

    fun observeTemplates(): Flow<List<CardTemplate>> = templateDao.observeAll()

    fun observeRecordCount(): Flow<Int> = recordDao.observeCount()

    fun observeLatestRecord(type: String): Flow<DeliveryRecord?> = recordDao.observeLatest(type)

    fun observeRecords(query: String, type: String?): Flow<List<DeliveryRecord>> =
        recordDao.search(query.trim(), type)

    fun observeAllRecords(): Flow<List<DeliveryRecord>> = recordDao.observeAll()

    suspend fun templateFor(type: String): CardTemplate? = templateDao.get(type)

    suspend fun allCodes(): List<String> = codeDao.allCodes()

    fun observeQuickSnippets(): Flow<List<QuickSnippet>> = quickDao.observeAll()

    // ---------- 模板 ----------

    suspend fun ensureDefaultTemplates() {
        CardType.ALL.forEach { type ->
            if (templateDao.get(type) == null) {
                templateDao.insertIfMissing(Defaults.template(type))
            }
        }
    }

    suspend fun saveTemplate(type: String, name: String, content: String, tutorialUrl: String, disclaimer: String) {
        templateDao.upsert(
            CardTemplate(
                type = type,
                name = name.trim().ifBlank { CardType.label(type) + " 模板" },
                content = content,
                tutorialUrl = tutorialUrl.trim(),
                disclaimer = disclaimer.trim(),
                updatedAt = Instant.now().toEpochMilli()
            )
        )
    }

    // ---------- 快捷文案 ----------

    suspend fun saveQuickSnippet(id: Long?, title: String, content: String): Long {
        val now = System.currentTimeMillis()
        val trimmedTitle = title.trim()
        return if (id == null || id <= 0L) {
            quickDao.insert(
                QuickSnippet(
                    title = trimmedTitle,
                    content = content,
                    createdAt = now,
                    updatedAt = now
                )
            )
        } else {
            quickDao.updateContent(id, trimmedTitle, content, now)
            id
        }
    }

    suspend fun deleteQuickSnippet(id: Long): Boolean = quickDao.deleteById(id) > 0

    // ---------- 导入 / 删除 ----------

    suspend fun importCodes(type: String, raw: String): ImportOutcome {
        val parsed = ImportParser.parse(raw)
        if (parsed.codes.isEmpty()) {
            return ImportOutcome(0, 0, parsed.totalLines, parsed.blankLines)
        }
        return db.withTransaction {
            val rowIds = codeDao.insertAll(parsed.codes.map { CardCode(code = it, type = type) })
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

    suspend fun deleteUnused(type: String): Int = codeDao.deleteUnused(type)

    // ---------- 发货 ----------

    suspend fun deliver(type: String, now: Long = System.currentTimeMillis()): DeliverOutcome {
        return try {
            db.withTransaction {
                val template = templateDao.get(type)
                    ?: return@withTransaction DeliverOutcome.NoTemplate
                val card = codeDao.firstUnused(type)
                    ?: return@withTransaction DeliverOutcome.NoStock

                val rendered = TemplateRenderer.render(template, card.code, now)
                val updated = codeDao.markGenerated(card.id, CardStatus.GENERATED, now)
                if (updated != 1) {
                    // 抛异常触发事务回滚，避免「扣了库存却没记录」
                    error("库存状态已变化，请重试")
                }

                val record = DeliveryRecord(
                    cardCodeId = card.id,
                    code = card.code,
                    type = type,
                    content = rendered.fullText,
                    createdAt = now,
                    status = DeliveryStatus.PENDING
                )
                val recordId = recordDao.insert(record)
                if (recordId <= 0) {
                    error("写入发货记录失败，库存未变动")
                }
                val remaining = codeDao.count(type, CardStatus.UNUSED)
                DeliverOutcome.Success(record.copy(id = recordId), remaining)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DeliverOutcome.Failed(e.message ?: "生成失败，库存未变动")
        }
    }

    private fun isPristineDefault(template: CardTemplate): Boolean {
        val default = Defaults.template(template.type)
        return template.name == default.name &&
            template.content == default.content &&
            template.tutorialUrl == default.tutorialUrl &&
            template.disclaimer == default.disclaimer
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

    // ---------- 备份 ----------

    suspend fun exportBackup(now: Long = System.currentTimeMillis()): BackupData = db.withTransaction {
        BackupData(
            exportedAt = now,
            cardCodes = codeDao.getAll(),
            templates = templateDao.getAll(),
            deliveryRecords = recordDao.getAll(),
            quickSnippets = quickDao.getAll()
        )
    }

    /**
     * @param replaceExisting true = 清空本机数据后覆盖；false = 合并（保留本机数据，补齐缺失项）
     */
    suspend fun restoreBackup(data: BackupData, replaceExisting: Boolean): RestoreOutcome {
        if (data.app != BackupJson.APP_ID) throw IllegalArgumentException("不是卡密管家的备份文件")

        return db.withTransaction {
            if (replaceExisting) {
                recordDao.clearAll()
                codeDao.clearAll()
                templateDao.clearAll()
                quickDao.clearAll()

                val codeRows = codeDao.insertAll(data.cardCodes)
                val templatesAdded = data.templates.count { template ->
                    templateDao.insertIfMissing(template)
                    true
                }
                val recordRows = recordDao.insertAll(data.deliveryRecords)
                val snippetRows = quickDao.insertAll(data.quickSnippets)
                RestoreOutcome(
                    codesAdded = codeRows.count { it != -1L },
                    recordsAdded = recordRows.count { it != -1L },
                    templatesAdded = templatesAdded,
                    snippetsAdded = snippetRows.count { it != -1L }
                )
            } else {
                // 合并：按卡密内容对齐，避免备份里的自增 id 与本机已有 id 冲突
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
                data.deliveryRecords.forEach { backup ->
                    val localCardId = idMap[backup.cardCodeId]
                        ?: codeDao.findByCode(backup.code)?.id
                        ?: return@forEach
                    if (recordDao.findByCardId(localCardId) == null) {
                        val inserted = recordDao.insert(backup.copy(id = 0L, cardCodeId = localCardId))
                        if (inserted > 0L) recordsAdded++
                    }
                }

                var templatesAdded = 0
                data.templates.forEach { backup ->
                    val local = templateDao.get(backup.type)
                    // 本机没有模板、或模板仍是出厂默认时，用备份里的模板覆盖；
                    // 用户已经改过的模板保持不动，避免「合并」把当前配置改回旧版本。
                    if (local == null || isPristineDefault(local)) {
                        templateDao.upsert(backup)
                        templatesAdded++
                    }
                }

                val existingContents = quickDao.getAll().mapTo(HashSet()) { it.content }
                var snippetsAdded = 0
                data.quickSnippets.forEach { backup ->
                    if (existingContents.add(backup.content)) {
                        val inserted = quickDao.insert(backup.copy(id = 0L))
                        if (inserted > 0L) snippetsAdded++
                    }
                }

                RestoreOutcome(
                    codesAdded = codesAdded,
                    recordsAdded = recordsAdded,
                    templatesAdded = templatesAdded,
                    snippetsAdded = snippetsAdded
                )
            }
        }
    }
}
