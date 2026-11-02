package com.example.cardmanager.ui

import com.example.cardmanager.data.QuickSnippet
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class QuickSnippetDraftTest {
    @Test fun concurrentAutosaveAndDismissInsertOnlyOnce() = runBlocking {
        val draft = QuickSnippetDraft(null)
        val inserted = mutableListOf<Long?>()
        val persist: suspend (Long?, String, String) -> Long = { id, _, _ ->
            delay(20)
            inserted += id
            id ?: 42L
        }
        listOf(
            async { draft.save("标题", "常用内容", persist) },
            async { draft.save("标题", "常用内容", persist) },
            async { draft.save("标题", "常用内容", persist) }
        ).awaitAll()
        assertEquals(listOf<Long?>(null), inserted)
        assertEquals(42L, draft.id)
    }

    @Test fun laterEditsUpdateSameRow() = runBlocking {
        val draft = QuickSnippetDraft(null)
        val ids = mutableListOf<Long?>()
        val contents = mutableListOf<String>()
        val persist: suspend (Long?, String, String) -> Long = { id, _, content ->
            ids += id
            contents += content
            id ?: 42L
        }
        draft.save("", "第一版", persist)
        draft.save("", "最终内容", persist)
        assertEquals(listOf(null, 42L), ids)
        assertEquals(listOf("第一版", "最终内容"), contents)
    }

    @Test fun blankNewDraftAndUnchangedExistingDraftDoNotWrite() = runBlocking {
        var writes = 0
        val persist: suspend (Long?, String, String) -> Long = { _, _, _ -> ++writes; 42L }
        QuickSnippetDraft(null).save(" ", "\n", persist)
        QuickSnippetDraft(QuickSnippet(id = 7L, title = "标题", content = "内容", createdAt = 1, updatedAt = 1))
            .save("标题", "内容", persist)
        assertEquals(0, writes)
    }

    @Test fun dismissedDeletedDraftCannotRecreateSnippet() = runBlocking {
        val draft = QuickSnippetDraft(QuickSnippet(id = 7L, title = "标题", content = "内容", createdAt = 1, updatedAt = 1))
        var deleted: Long? = null
        var writes = 0
        draft.delete { deleted = it }
        draft.save("修改后", "内容") { _, _, _ -> ++writes; 8L }
        assertEquals(7L, deleted)
        assertEquals(0, writes)
    }

    @Test fun imageOnlyDraftIsSavedAndImageChangesArePersisted() = runBlocking {
        val draft = QuickSnippetDraft(null)
        val saved = mutableListOf<String>()
        val images = com.example.cardmanager.util.ImageNames.encode(listOf("a".repeat(64) + ".png"))
        val persist: suspend (Long?, String, String, String) -> Long = { _, _, _, json -> saved += json; 4L }
        draft.save("", "", images, persist)
        draft.save("", "", images, persist)
        draft.save("", "", "[]", persist)
        assertEquals(listOf(images, "[]"), saved)
        assertEquals(4L, draft.id)
    }
}
