package com.example.cardmanager.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.R
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.data.CardCode
import com.example.cardmanager.data.CardTemplate
import com.example.cardmanager.data.CardTypeEntity
import com.example.cardmanager.data.DeliveryRecord
import com.example.cardmanager.data.TypeStatusCount
import com.example.cardmanager.repository.CardRepository
import com.example.cardmanager.repository.DeliverOutcome
import com.example.cardmanager.repository.UndoOutcome
import com.example.cardmanager.util.AppPrefs
import com.example.cardmanager.util.TemplateRenderer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TypeStat(
    val key: String,
    val name: String,
    val unused: Int,
    val generated: Int,
    val shipped: Int
)

data class DeliverUiState(
    val types: List<TypeStat> = emptyList(),
    val type: String = "",
    val preview: TemplateRenderer.Rendered? = null,
    val currentRecord: DeliveryRecord? = null,
    val nextCard: CardCode? = null,
    val reservedCard: CardCode? = null,
    val latestRecord: DeliveryRecord? = null,
    val busy: Boolean = false,
    val manualSelection: Boolean = false,
    val selectionUnavailable: Boolean = false,
    val selectionConflict: Boolean = false
) {
    val currentStat: TypeStat? get() = types.firstOrNull { it.key == type }
    val unused: Int get() = currentStat?.unused ?: 0
    val waiting: Int get() = unused + (currentStat?.generated ?: 0)
    val currentTypeName: String get() = currentStat?.name ?: type
}

sealed interface DeliverEvent {
    data class Generated(val record: DeliveryRecord, val remaining: Int) : DeliverEvent
    data class Shipped(val recordId: Long) : DeliverEvent
    data class Undone(val code: String, val expired: Boolean) : DeliverEvent
    data class Copied(val content: String) : DeliverEvent
    data class NoStock(val type: String) : DeliverEvent
    data class Message(val text: String) : DeliverEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class DeliverViewModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {

    private val repository: CardRepository = (app as CardManagerApp).repository
    private val prefs: AppPrefs = (app as CardManagerApp).prefs

    private val requestedType = MutableStateFlow(prefs.selectedTypeOrNull)
    private val busy = MutableStateFlow(false)
    private var selectionRejected: Boolean = saved["selectionRejected"] ?: false
    private val selectedRequest = MutableStateFlow<Pair<String, Long>?>(
        saved.get<Long>("chosenCard")?.let { id -> saved.get<String>("chosenType")?.let { it to id } }
    )
    private fun rememberSelection(value: Pair<String, Long>?) {
        selectionRejected = false
        saved["selectionRejected"] = false
        selectedRequest.value = value
        saved["chosenCard"] = value?.second
        saved["chosenType"] = value?.first
    }

    private val _events = MutableSharedFlow<DeliverEvent>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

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

    private data class Base(
        val types: List<CardTypeEntity>,
        val type: String,
        val counts: List<TypeStatusCount>,
        val templates: List<CardTemplate>,
        val current: DeliveryRecord?,
        val candidates: List<CardCode>,
        val latest: DeliveryRecord?,
        val busy: Boolean,
        val selection: Pair<String, Long>?,
        val cards: List<CardCode>
    )

    // Scope all queue reads to one type so switching types cannot reuse another type's card.
    private val baseFlow = activeType.flatMapLatest { type -> combine(
        repository.observeTypes(),
        repository.observeCounts(),
        repository.observeTemplates(),
        repository.observePendingRecord(type),
        repository.observeAvailableCodes(type),
        repository.observeLatestRecord(type),
        busy,
        selectedRequest,
        repository.observeCodes(type)
    ) { values: Array<Any?> ->
        @Suppress("UNCHECKED_CAST")
        Base(
            values[0] as List<CardTypeEntity>,
            type,
            values[1] as List<TypeStatusCount>,
            values[2] as List<CardTemplate>,
            values[3] as DeliveryRecord?,
            values[4] as List<CardCode>,
            values[5] as DeliveryRecord?,
            values[6] as Boolean,
            values[7] as Pair<String, Long>?,
            values[8] as List<CardCode>
        )
    } }

    val uiState: StateFlow<DeliverUiState> = baseFlow.map { base ->
        val template = base.templates.firstOrNull { it.type == base.type }
        val current = base.current?.takeIf { it.type == base.type }
        val requested = base.selection?.takeIf { it.first == base.type }
        if (requested != null && current != null && requested.second != current.cardCodeId) {
            selectionRejected = true
            saved["selectionRejected"] = true
        }
        val conflict = requested != null && selectionRejected
        val next = if (conflict) null else if (requested == null) base.candidates.firstOrNull()
            else base.candidates.firstOrNull { it.id == requested.second }
        val unavailable = current == null && requested != null && next == null
        val preview = if (conflict) TemplateRenderer.Rendered("本次指定未执行，请先处理待确认发货的卡密", emptyList()) else current?.let {
            TemplateRenderer.renderSnapshot(it.content, template?.disclaimer)
        } ?: template?.let { TemplateRenderer.render(it, next?.code ?: EXAMPLE_CODE) }
        val stats = base.types.map { entity ->
            TypeStat(
                key = entity.key,
                name = entity.name,
                unused = count(base.counts, entity.key, CardStatus.UNUSED),
                generated = count(base.counts, entity.key, CardStatus.GENERATED),
                shipped = count(base.counts, entity.key, CardStatus.SHIPPED)
            )
        }.sortedByDescending { it.unused > 0 }
        DeliverUiState(
            types = stats,
            type = base.type,
            preview = preview,
            currentRecord = current,
            nextCard = next,
            reservedCard = base.cards.firstOrNull { it.id == current?.cardCodeId },
            latestRecord = base.latest,
            busy = base.busy,
            manualSelection = requested != null,
            selectionUnavailable = unavailable,
            selectionConflict = conflict
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DeliverUiState())

    fun selectType(type: String) {
        if (requestedType.value != type) rememberSelection(null)
        prefs.selectedType = type
        requestedType.value = type
    }

    fun syncSelectedTypeFromPrefs() {
        val saved = prefs.selectedTypeOrNull ?: return
        if (requestedType.value != saved) {
            rememberSelection(null)
            requestedType.value = saved
        }
    }

    fun selectCard(type: String, id: Long?) {
        selectType(type)
        rememberSelection(id?.let { type to it })
    }

    fun generate(expectedType: String, expectedCardId: Long) {
        if (busy.value) return
        val state = uiState.value
        val type = state.type
        if (type != expectedType || state.nextCard?.id != expectedCardId || state.selectionUnavailable || state.selectionConflict) {
            _events.tryEmit(DeliverEvent.Message("所选卡密已变化，请重新确认"))
            return
        }
        busy.value = true
        viewModelScope.launch {
            try {
                when (val outcome = repository.deliver(type, cardId = expectedCardId, immediate = true)) {
                    is DeliverOutcome.Success -> {
                        rememberSelection(null)
                        _events.emit(DeliverEvent.Generated(outcome.record, outcome.remaining))
                    }
                    DeliverOutcome.NoStock -> _events.emit(DeliverEvent.NoStock(type))
                    DeliverOutcome.NoTemplate -> _events.emit(
                        DeliverEvent.Message(getApplication<Application>().getString(R.string.deliver_no_template))
                    )
                    is DeliverOutcome.Failed -> _events.emit(
                        DeliverEvent.Message(
                            getApplication<Application>().getString(
                                R.string.deliver_generate_failed,
                                outcome.message
                            )
                        )
                    )
                }
            } finally {
                busy.value = false
            }
        }
    }

    fun copyCurrent() {
        val record = uiState.value.currentRecord ?: return
        _events.tryEmit(DeliverEvent.Copied(record.content))
    }

    fun copyLatest() {
        val record = uiState.value.latestRecord ?: return
        _events.tryEmit(DeliverEvent.Copied(record.content))
    }

    fun markCurrentShipped(recordId: Long) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                val ok = repository.markShipped(recordId)
                if (ok) _events.emit(DeliverEvent.Shipped(recordId))
                else _events.emit(DeliverEvent.Message("记录已变化，请刷新后重试"))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.emit(DeliverEvent.Message("确认出库失败，请重试"))
            } finally {
                busy.value = false
            }
        }
    }

    fun undoDelivery(recordId: Long) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                when (val outcome = repository.undoDelivery(recordId)) {
                    is UndoOutcome.Success -> _events.emit(DeliverEvent.Undone(outcome.code, outcome.expired))
                    UndoOutcome.NotFound -> _events.emit(DeliverEvent.Message("记录已不存在，请刷新后查看"))
                    UndoOutcome.CardDeleted -> _events.emit(DeliverEvent.Message("原卡密已从库存删除，无法放回库存"))
                    is UndoOutcome.Failed -> _events.emit(DeliverEvent.Message(outcome.message))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.emit(DeliverEvent.Message("撤回失败，请重试"))
            } finally {
                busy.value = false
            }
        }
    }

    private fun count(list: List<TypeStatusCount>, type: String, status: String): Int =
        list.firstOrNull { it.type == type && it.status == status }?.count ?: 0

    private companion object {
        const val EXAMPLE_CODE = "ABCD-1234-EFGH"
    }
}
