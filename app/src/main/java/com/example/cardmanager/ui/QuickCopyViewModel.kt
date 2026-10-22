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

    suspend fun save(id: Long?, title: String, content: String): Long =
        repository.saveQuickSnippet(id, title, content)

    fun delete(id: Long) {
        viewModelScope.launch {
            repository.deleteQuickSnippet(id)
            _events.emit(getApplication<Application>().getString(R.string.quick_deleted))
        }
    }
}
