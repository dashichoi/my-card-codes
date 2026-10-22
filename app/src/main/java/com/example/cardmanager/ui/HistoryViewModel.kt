package com.example.cardmanager.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.R
import com.example.cardmanager.data.CardType
import com.example.cardmanager.data.DeliveryRecord
import com.example.cardmanager.repository.CardRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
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

data class HistoryUiState(
    val records: List<DeliveryRecord> = emptyList(),
    val allCount: Int = 0,
    val countA: Int = 0,
    val countB: Int = 0,
    val query: String = "",
    val typeFilter: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class HistoryViewModel(app: Application) : AndroidViewModel(app) {

    private val repository: CardRepository = (app as CardManagerApp).repository

    private val query = MutableStateFlow("")
    private val typeFilter = MutableStateFlow<String?>(null)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    val uiState: StateFlow<HistoryUiState> = combine(
        repository.observeAllRecords(),
        query.debounce(250).distinctUntilChanged(),
        typeFilter
    ) { all, q, filter ->
        val filtered = all.filter { record ->
            val matchType = filter == null || record.type == filter
            val matchQuery = q.isBlank() ||
                record.code.contains(q, ignoreCase = true) ||
                record.content.contains(q, ignoreCase = true)
            matchType && matchQuery
        }
        HistoryUiState(
            records = filtered,
            allCount = all.size,
            countA = all.count { it.type == CardType.A },
            countB = all.count { it.type == CardType.B },
            query = q,
            typeFilter = filter
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())

    fun setQuery(value: String) {
        query.value = value
    }

    fun setTypeFilter(type: String?) {
        typeFilter.value = type
    }

    fun markShipped(record: DeliveryRecord) {
        viewModelScope.launch {
            if (repository.markShipped(record.id)) {
                _events.emit(getApplication<Application>().getString(R.string.deliver_marked_shipped))
            }
        }
    }
}
