package com.example.cardmanager.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.R
import com.example.cardmanager.data.CardTypeEntity
import com.example.cardmanager.data.DeliveryRecord
import com.example.cardmanager.repository.CardRepository
import com.example.cardmanager.repository.UndoOutcome
import com.example.cardmanager.util.CardExpiry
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
    val pendingRecords: List<DeliveryRecord> = emptyList(),
    val statusFilter: String? = null,
    val dateFilter: HistoryDateFilter = HistoryDateFilter.ALL
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class HistoryViewModel(app: Application) : AndroidViewModel(app) {

    private val repository: CardRepository = (app as CardManagerApp).repository

    private val query = MutableStateFlow("")
    private val typeFilter = MutableStateFlow<String?>(null)
    private val filters = MutableStateFlow(HistoryFilters())

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    val uiState: StateFlow<HistoryUiState> = combine(
        repository.observeAllRecords(),
        repository.observeAllTypes(),
        query.debounce(250).distinctUntilChanged(),
        combine(typeFilter, filters, CardExpiry.clock()) { type, extra, now -> Triple(type, extra, now) }
    ) { all, types, q, selection ->
        val (filter, extra, now) = selection
        // 过滤条件指向已删除类型时自动复位
        val validFilter = filter?.takeIf { f -> types.any { it.key == f } }
        val filtered = all.filter { record ->
            val matchType = validFilter == null || record.type == validFilter
            val matchQuery = q.isBlank() ||
                record.code.contains(q, ignoreCase = true) ||
                record.content.contains(q, ignoreCase = true) ||
                types.firstOrNull { it.key == record.type }?.name?.contains(q, ignoreCase = true) == true
            matchType && matchQuery && HistoryFilterPolicy.matches(record, extra, now)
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
            pendingRecords = all.filter { it.status == com.example.cardmanager.data.DeliveryStatus.PENDING },
            statusFilter = extra.status, dateFilter = extra.date
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())

    fun setQuery(value: String) {
        query.value = value
    }

    fun setTypeFilter(type: String?) {
        typeFilter.value = type
    }

    fun setStatusFilter(status: String?) { filters.value = filters.value.copy(status = status) }
    fun setDateFilter(date: HistoryDateFilter) { filters.value = filters.value.copy(date = date) }

    fun markShipped(record: DeliveryRecord) {
        viewModelScope.launch {
            try {
                if (repository.markShipped(record.id)) {
                    _events.emit(getApplication<Application>().getString(R.string.deliver_marked_shipped))
                } else _events.emit("记录状态已变化，请刷新后重试")
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { _events.emit(e.message ?: "确认失败，任务保留，可重试") }
        }
    }

    fun undoDelivery(record: DeliveryRecord) {
        viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                when (val outcome = repository.undoDelivery(record.id)) {
                    is UndoOutcome.Success -> _events.emit(
                        app.getString(if (outcome.expired) R.string.deliver_undone_expired else R.string.deliver_undone)
                    )
                    UndoOutcome.NotFound -> _events.emit("记录已不存在，请刷新后查看")
                    UndoOutcome.CardDeleted -> _events.emit("原卡密已从库存删除，无法放回库存")
                    is UndoOutcome.Failed -> _events.emit(outcome.message)
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { _events.emit(e.message ?: "撤回失败，请重试") }
        }
    }
}
