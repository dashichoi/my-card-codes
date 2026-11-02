package com.example.cardmanager.ui

import com.example.cardmanager.data.QuickSnippet
import com.example.cardmanager.util.ImageNames
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One editor session: serialize autosave, completion, dismissal and deletion. */
class QuickSnippetDraft(snippet: QuickSnippet?) {
    private val mutex = Mutex()
    var id: Long? = snippet?.id
        private set
    private var deleted = false
    private var savedTitle: String? = snippet?.title
    private var savedContent: String? = snippet?.content
    private var savedImagesJson: String = snippet?.imagesJson ?: "[]"

    suspend fun save(title: String, content: String, persist: suspend (Long?, String, String) -> Long): Long? =
        save(title, content, savedImagesJson) { id, t, c, _ -> persist(id, t, c) }

    suspend fun save(title: String, content: String, imagesJson: String,
                     persist: suspend (Long?, String, String, String) -> Long): Long? =
        mutex.withLock {
            if (deleted || (id == null && title.isBlank() && content.isBlank() && ImageNames.decode(imagesJson).isEmpty())) return@withLock id
            if (title == savedTitle && content == savedContent && imagesJson == savedImagesJson) return@withLock id
            id = persist(id, title, content, imagesJson)
            savedTitle = title
            savedContent = content
            savedImagesJson = imagesJson
            id
        }

    suspend fun delete(remove: suspend (Long) -> Unit) = mutex.withLock {
        id?.let { remove(it) }
        deleted = true
    }
}
