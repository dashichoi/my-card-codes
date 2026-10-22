package com.example.cardmanager.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.R
import com.example.cardmanager.data.CardCode
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.data.CardTypeEntity
import com.example.cardmanager.data.TypeStatusCount
import com.example.cardmanager.repository.CardRepository
import com.example.cardmanager.repository.ImportOutcome
import com.example.cardmanager.util.AppPrefs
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
    val counts: List<TypeStatusCount> = emptyList()
) {
    fun count(type: String, status: String): Int =
        counts.firstOrNull { it.type == type && it.status == status }?.count ?: 0

    fun total(type: String): Int =
        count(type, CardStatus.UNUSED) + count(type, CardStatus.GENERATED) + count(type, CardStatus.SHIPPED)

    fun typeName(key: String): String = types.firstOrNull { it.key == key }?.name ?: key
}

sealed interface InventoryEvent {
    data class Imported(val outcome: ImportOutcome) : InventoryEvent
    data class Message(val text: String) : InventoryEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class InventoryViewModel(app: Application) : AndroidViewModel(app) {

    private val repository: CardRepository = (app as CardManagerApp).repository
    private val prefs: AppPrefs = (app as CardManagerApp).prefs

    private val requestedType = MutableStateFlow(prefs.selectedType)

    private val _events = MutableSharedFlow<InventoryEvent>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    /** 当前生效类型：请求的类型存在就用它，否则回退到列表第一个。 */
    private val activeType = combine(requestedType, repository.observeTypes()) { requested, types ->
        val valid = types.firstOrNull { it.key == requested }?.key
            ?: types.firstOrNull()?.key
            ?: ""
        if (valid.isNotEmpty() && valid != requested) prefs.selectedType = valid
        valid
    }

    val uiState: StateFlow<InventoryUiState> = combine(
        repository.observeTypes(),
        activeType,
        activeType.flatMapLatest { repository.observeCodes(it) },
        repository.observeCounts()
    ) { types, type, codes, counts ->
        InventoryUiState(types, type, codes, counts)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InventoryUiState())

    fun selectType(type: String) {
        prefs.selectedType = type
        requestedType.value = type
    }

    suspend fun allCodes(): Set<String> = repository.allCodes().toHashSet()

    fun importText(raw: String) {
        viewModelScope.launch {
            val type = activeType.stateIn(viewModelScope).value
            try {
                val outcome = repository.importCodes(type, raw)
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
            val type = activeType.stateIn(viewModelScope).value
            val removed = repository.deleteUnused(type)
            _events.emit(
                InventoryEvent.Message(
                    getApplication<Application>().getString(R.string.inventory_clear_done, removed)
                )
            )
        }
    }
}
