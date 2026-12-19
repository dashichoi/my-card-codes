package com.example.cardmanager.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.R
import com.example.cardmanager.data.CardCode
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.data.CardTypeEntity
import com.example.cardmanager.data.TypeStatusCount
import com.example.cardmanager.repository.CardRepository
import com.example.cardmanager.repository.ImportOutcome
import com.example.cardmanager.repository.UndoOutcome
import com.example.cardmanager.util.AppPrefs
import com.example.cardmanager.util.CardExpiry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class InventoryUiState(
    val types: List<CardTypeEntity> = emptyList(),
    val type: String = "",
    val codes: List<CardCode> = emptyList(),
    val counts: List<TypeStatusCount> = emptyList(),
    val filter: InventoryFilter = InventoryFilter(),
    val matchingCodes: List<CardCode> = codes
) {
    fun count(type: String, status: String): Int =
        counts.firstOrNull { it.type == type && it.status == status }?.count ?: 0

    fun total(type: String): Int =
        count(type, CardStatus.UNUSED) + count(type, CardStatus.GENERATED) + count(type, CardStatus.SHIPPED) + count(type, CardStatus.EXPIRED)

    fun typeName(key: String): String = types.firstOrNull { it.key == key }?.name ?: key
}

sealed interface InventoryEvent {
    data class Imported(val outcome: ImportOutcome) : InventoryEvent
    data class Message(val text: String) : InventoryEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class InventoryViewModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {

    private val repository: CardRepository = (app as CardManagerApp).repository
    private val prefs: AppPrefs = (app as CardManagerApp).prefs

    private val requestedType = MutableStateFlow(prefs.selectedTypeOrNull)
    private val filter = MutableStateFlow(InventoryFilter(saved["query"] ?: "", saved["status"] ?: "", saved["expiry"] ?: "", saved["batch"] ?: ""))
    val searchQuery: String get() = filter.value.query
    fun filter(query: String = filter.value.query, status: String = filter.value.status, expiry: String = filter.value.expiry, batch: String = filter.value.batch) {
        saved["query"] = query; saved["status"] = status; saved["expiry"] = expiry
        saved["batch"] = batch
        filter.value = InventoryFilter(query, status, expiry, batch)
    }

    private val _events = MutableSharedFlow<InventoryEvent>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    /** 当前生效类型：请求的类型存在就用它，否则优先回退到有库存类型，再回退到列表第一个。 */
    private val activeType = combine(
        requestedType,
        repository.observeTypes(),
        repository.observeCounts()
    ) { requested, types, counts ->
        val valid = requested?.takeIf { key -> types.any { it.key == key } }
            ?: types.firstOrNull { t ->
                counts.any { it.type == t.key && it.status == CardStatus.UNUSED && it.count > 0 }
            }?.key
            ?: types.firstOrNull()?.key
            ?: ""
        if (requested != null && valid.isNotEmpty() && valid != requested) {
            prefs.selectedType = valid
        }
        valid
    }

    private val baseState = combine(
        repository.observeTypes(),
        activeType,
        activeType.flatMapLatest { repository.observeCodes(it) },
        repository.observeCounts()
    ) { types, type, codes, counts ->
        InventoryUiState(types.sortedByDescending { entity ->
            counts.any { it.type == entity.key && it.status == CardStatus.UNUSED && it.count > 0 }
        }, type, codes.filter { it.type == type }, counts)
    }
    val uiState: StateFlow<InventoryUiState> = combine(baseState, filter, CardExpiry.clock()) { state, filter, now ->
        state.copy(filter = filter, matchingCodes = filter.apply(state.codes, now))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InventoryUiState())

    fun selectType(type: String) {
        if (type != requestedType.value) filter(batch = "")
        prefs.selectedType = type
        requestedType.value = type
    }

    fun syncSelectedTypeFromPrefs() {
        val saved = prefs.selectedTypeOrNull ?: return
        if (saved != requestedType.value) {
            filter(batch = "")
            requestedType.value = saved
        }
    }

    suspend fun allCodes(): Set<String> = repository.allCodes().toHashSet()

    fun importText(type: String, raw: String, expiresAt: Long?) {
        viewModelScope.launch {
            try {
                val outcome = repository.importCodes(type, raw, expiresAt)
                _events.emit(InventoryEvent.Imported(outcome))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.emit(
                    InventoryEvent.Message(
                        getApplication<Application>().getString(
                            R.string.import_failed,
                            e.message ?: "未知错误"
                        )
                    )
                )
            }
        }
    }

    fun updateExpiry(id: Long, expiresAt: Long?) {
        viewModelScope.launch {
            try {
                val updated = repository.updateExpiry(id, expiresAt)
                _events.emit(InventoryEvent.Message(if (updated) "有效期已更新" else "卡密不存在"))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _events.emit(InventoryEvent.Message("有效期更新失败，请重试"))
            }
        }
    }

    private var markingShipped = false
    fun markCardShipped(id: Long) {
        if (markingShipped) return
        markingShipped = true
        viewModelScope.launch {
            try {
                val done = repository.markCardShipped(id)
                _events.emit(InventoryEvent.Message(if (done) "已标记发货" else "卡密状态已变化，未修改"))
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { _events.emit(InventoryEvent.Message("标记失败，请重试")) }
            finally { markingShipped = false }
        }
    }

    fun undoCardDelivery(id: Long) {
        if (markingShipped) return
        markingShipped = true
        viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                when (val outcome = repository.undoCardDelivery(id)) {
                    is UndoOutcome.Success -> _events.emit(
                        InventoryEvent.Message(
                            app.getString(if (outcome.expired) R.string.deliver_undone_expired else R.string.deliver_undone)
                        )
                    )
                    UndoOutcome.NotFound, UndoOutcome.CardDeleted -> _events.emit(InventoryEvent.Message("卡密已不存在"))
                    is UndoOutcome.Failed -> _events.emit(InventoryEvent.Message(outcome.message))
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { _events.emit(InventoryEvent.Message("撤回失败，请重试")) }
            finally { markingShipped = false }
        }
    }

    fun deleteCode(id: Long) {
        viewModelScope.launch {
            repository.deleteCode(id)
            _events.emit(
                InventoryEvent.Message(
                    getApplication<Application>().getString(R.string.inventory_deleted)
                )
            )
        }
    }

    fun clearUnused() {
        viewModelScope.launch {
            val type = uiState.value.type
            if (type.isBlank()) return@launch
            val removed = repository.deleteUnused(type)
            _events.emit(
                InventoryEvent.Message(
                    getApplication<Application>().getString(R.string.inventory_clear_done, removed)
                )
            )
        }
    }
}
