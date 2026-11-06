package com.example.cardmanager.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.R
import com.example.cardmanager.data.CardTypeEntity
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

data class TypeFilterChip(
    val key: String,   // "" = 全部
    val name: String,
    val count: Int
)

data class HistoryUiState(
    val records: List<DeliveryRecord> = emptyList(),
    val allCount: Int = 0,
    val chips: List<TypeFilterChip> = emptyList(),
    val query: String = "",
    val typeFilter: String? = null,
    val typeNames: Map<String, String> = emptyMap(),
    val pendingRecords: List<DeliveryRecord> = emptyList()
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
        repository.observeTypes(),
        query.debounce(250).distinctUntilChanged(),
        typeFilter
    ) { all, types, q, filter ->
        // 过滤条件指向已删除类型时自动复位
        val validFilter = filter?.takeIf { f -> types.any { it.key == f } }
        val filtered = all.filter { record ->
            val matchType = validFilter == null || record.type == validFilter
            val matchQuery = q.isBlank() ||
                record.code.contains(q, ignoreCase = true) ||
                record.content.contains(q, ignoreCase = true)
            matchType && matchQuery
        }
        val chips = mutableListOf<TypeFilterChip>()
        chips += TypeFilterChip("", "", all.size)  // 全部，name 在 Fragment 填
        types.forEach { t ->
            chips += TypeFilterChip(t.key, t.name, all.count { it.type == t.key })
        }
        HistoryUiState(
            records = filtered,
            allCount = all.size,
            chips = chips,
            query = q,
            typeFilter = validFilter,
            typeNames = types.associate { it.key to it.name },
            pendingRecords = all.filter { it.status == com.example.cardmanager.data.DeliveryStatus.PENDING }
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
