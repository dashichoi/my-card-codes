package com.example.cardmanager.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.R
import com.example.cardmanager.data.QuickSnippet
import com.example.cardmanager.repository.CardRepository
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.async

data class QuickUiState(
    val items: List<QuickSnippet> = emptyList(),
    val allCount: Int = 0,
    val query: String = ""
)

@OptIn(FlowPreview::class)
class QuickCopyViewModel(app: Application) : AndroidViewModel(app) {

    private val repository: CardRepository = (app as CardManagerApp).repository

    private val query = MutableStateFlow("")

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    val uiState: StateFlow<QuickUiState> = combine(
        repository.observeQuickSnippets(),
        query.debounce(200).distinctUntilChanged()
    ) { items, q ->
        val filtered = if (q.isBlank()) {
            items
        } else {
            items.filter {
                it.title.contains(q, ignoreCase = true) ||
                    it.content.contains(q, ignoreCase = true)
            }
        }
        QuickUiState(items = filtered, allCount = items.size, query = q)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), QuickUiState())

    fun setQuery(value: String) {
        query.value = value
    }
    fun cleanImages() { viewModelScope.launch { repository.collectUnusedImages() } }

    fun togglePin(snippet: QuickSnippet) {
        viewModelScope.launch {
            try {
                repository.setQuickSnippetPinned(snippet.id, !snippet.isPinned)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { _events.emit("置顶操作失败，请重试") }
        }
    }

    // These writes belong to the ViewModel so closing an editor does not cancel an insert midway.
    fun save(draft: QuickSnippetDraft, title: String, content: String, imagesJson: String = "[]") = viewModelScope.async {
        draft.save(title, content, imagesJson, repository::saveQuickSnippet)
    }

    fun delete(draft: QuickSnippetDraft) {
        viewModelScope.launch {
            try {
                draft.delete { repository.deleteQuickSnippet(it) }
                _events.emit(getApplication<Application>().getString(R.string.quick_deleted))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.emit(getApplication<Application>().getString(R.string.quick_delete_failed))
            }
        }
    }
}
