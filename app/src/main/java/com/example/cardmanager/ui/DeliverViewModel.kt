package com.example.cardmanager.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.R
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.data.CardTemplate
import com.example.cardmanager.data.CardTypeEntity
import com.example.cardmanager.data.DeliveryRecord
import com.example.cardmanager.data.TypeStatusCount
import com.example.cardmanager.repository.CardRepository
import com.example.cardmanager.repository.DeliverOutcome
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
    val latestRecord: DeliveryRecord? = null,
    val busy: Boolean = false
) {
    val currentStat: TypeStat? get() = types.firstOrNull { it.key == type }
    val unused: Int get() = currentStat?.unused ?: 0
    val currentTypeName: String get() = currentStat?.name ?: type
}

sealed interface DeliverEvent {
    data class Generated(val content: String, val remaining: Int) : DeliverEvent
    data class Copied(val content: String) : DeliverEvent
    data class NoStock(val type: String) : DeliverEvent
    data class Message(val text: String) : DeliverEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class DeliverViewModel(app: Application) : AndroidViewModel(app) {

    private val repository: CardRepository = (app as CardManagerApp).repository
    private val prefs: AppPrefs = (app as CardManagerApp).prefs

    private val requestedType = MutableStateFlow(prefs.selectedType)
    private val currentRecord = MutableStateFlow<DeliveryRecord?>(null)
    private val busy = MutableStateFlow(false)

    private val _events = MutableSharedFlow<DeliverEvent>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    private val activeType = combine(requestedType, repository.observeTypes()) { requested, types ->
        val valid = types.firstOrNull { it.key == requested }?.key
            ?: types.firstOrNull()?.key
            ?: ""
        if (valid.isNotEmpty() && valid != requested) prefs.selectedType = valid
        valid
    }

    private data class Base(
        val types: List<CardTypeEntity>,
        val type: String,
        val counts: List<TypeStatusCount>,
        val templates: List<CardTemplate>,
        val current: DeliveryRecord?,
        val busy: Boolean
    )

    private val baseFlow = combine(
        repository.observeTypes(),
        activeType,
        repository.observeCounts(),
        repository.observeTemplates(),
        currentRecord,
        busy
    ) { values: Array<Any?> ->
        @Suppress("UNCHECKED_CAST")
        Base(
            values[0] as List<CardTypeEntity>,
            values[1] as String,
            values[2] as List<TypeStatusCount>,
            values[3] as List<CardTemplate>,
            values[4] as DeliveryRecord?,
            values[5] as Boolean
        )
    }

    private val latestFlow = activeType.flatMapLatest { repository.observeLatestRecord(it) }

    val uiState: StateFlow<DeliverUiState> = combine(baseFlow, latestFlow) { base, latest ->
        val template = base.templates.firstOrNull { it.type == base.type }
        val current = base.current?.takeIf { it.type == base.type }
        val preview = template?.let {
            TemplateRenderer.render(it, current?.code ?: EXAMPLE_CODE)
        }
        val stats = base.types.map { entity ->
            TypeStat(
                key = entity.key,
                name = entity.name,
                unused = count(base.counts, entity.key, CardStatus.UNUSED),
                generated = count(base.counts, entity.key, CardStatus.GENERATED),
                shipped = count(base.counts, entity.key, CardStatus.SHIPPED)
            )
        }
        DeliverUiState(
            types = stats,
            type = base.type,
            preview = preview,
            currentRecord = current,
            latestRecord = latest,
            busy = base.busy
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DeliverUiState())

    fun selectType(type: String) {
        prefs.selectedType = type
        currentRecord.value = null
        requestedType.value = type
    }

    fun generate() {
        if (busy.value) return
        viewModelScope.launch {
            val type = uiState.value.type
            if (type.isEmpty()) return@launch
            busy.value = true
            try {
                when (val outcome = repository.deliver(type)) {
                    is DeliverOutcome.Success -> {
                        currentRecord.value = outcome.record
                        _events.emit(DeliverEvent.Generated(outcome.record.content, outcome.remaining))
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

    fun markCurrentShipped() {
        val record = uiState.value.currentRecord ?: return
        viewModelScope.launch {
            val ok = repository.markShipped(record.id)
            if (ok) {
                currentRecord.value = null
                _events.emit(
                    DeliverEvent.Message(
                        getApplication<Application>().getString(R.string.deliver_marked_shipped)
                    )
                )
            }
        }
    }

    private fun count(list: List<TypeStatusCount>, type: String, status: String): Int =
        list.firstOrNull { it.type == type && it.status == status }?.count ?: 0

    private companion object {
        const val EXAMPLE_CODE = "ABCD-1234-EFGH"
    }
}
