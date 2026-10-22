package com.example.cardmanager.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.R
import com.example.cardmanager.data.CardCode
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.data.CardType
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
    val type: String = CardType.A,
    val codes: List<CardCode> = emptyList(),
    val counts: List<TypeStatusCount> = emptyList()
) {
    fun count(type: String, status: String): Int =
        counts.firstOrNull { it.type == type && it.status == status }?.count ?: 0

    fun total(type: String): Int =
        count(type, CardStatus.UNUSED) + count(type, CardStatus.GENERATED) + count(type, CardStatus.SHIPPED)
}

sealed interface InventoryEvent {
    data class Imported(val outcome: ImportOutcome) : InventoryEvent
    data class Message(val text: String) : InventoryEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class InventoryViewModel(app: Application) : AndroidViewModel(app) {

    private val repository: CardRepository = (app as CardManagerApp).repository
    private val prefs: AppPrefs = (app as CardManagerApp).prefs

    private val typeFlow = MutableStateFlow(prefs.selectedType)

    private val _events = MutableSharedFlow<InventoryEvent>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    val uiState: StateFlow<InventoryUiState> = combine(
        typeFlow,
        typeFlow.flatMapLatest { repository.observeCodes(it) },
        repository.observeCounts()
    ) { type, codes, counts ->
        InventoryUiState(type, codes, counts)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InventoryUiState())

    fun selectType(type: String) {
        val normalized = CardType.from(type)
        if (typeFlow.value == normalized) return
        prefs.selectedType = normalized
        typeFlow.value = normalized
    }

    suspend fun allCodes(): Set<String> = repository.allCodes().toHashSet()

    fun importText(raw: String) {
        val type = typeFlow.value
        viewModelScope.launch {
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
        val type = typeFlow.value
        viewModelScope.launch {
            val removed = repository.deleteUnused(type)
            _events.emit(
                InventoryEvent.Message(
                    getApplication<Application>().getString(R.string.inventory_clear_done, removed)
                )
            )
        }
    }
}
