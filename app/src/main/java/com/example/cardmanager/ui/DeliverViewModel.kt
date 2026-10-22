package com.example.cardmanager.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.R
import com.example.cardmanager.data.CardStatus
import com.example.cardmanager.data.CardTemplate
import com.example.cardmanager.data.CardType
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

data class DeliverUiState(
    val type: String = CardType.A,
    val unusedA: Int = 0,
    val generatedA: Int = 0,
    val shippedA: Int = 0,
    val unusedB: Int = 0,
    val generatedB: Int = 0,
    val shippedB: Int = 0,
    val preview: TemplateRenderer.Rendered? = null,
    val currentRecord: DeliveryRecord? = null,
    val latestRecord: DeliveryRecord? = null,
    val busy: Boolean = false
) {
    val unused: Int get() = if (type == CardType.B) unusedB else unusedA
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

    private val typeFlow = MutableStateFlow(prefs.selectedType)
    private val currentRecord = MutableStateFlow<DeliveryRecord?>(null)
    private val busy = MutableStateFlow(false)

    private val _events = MutableSharedFlow<DeliverEvent>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    private data class Base(
        val type: String,
        val counts: List<TypeStatusCount>,
        val templates: List<CardTemplate>,
        val current: DeliveryRecord?
    )

    private val baseFlow = combine(
        typeFlow,
        repository.observeCounts(),
        repository.observeTemplates(),
        currentRecord
    ) { type, counts, templates, current ->
        Base(type, counts, templates, current)
    }

    private val latestFlow = typeFlow.flatMapLatest { repository.observeLatestRecord(it) }

    val uiState: StateFlow<DeliverUiState> = combine(
        combine(baseFlow, busy) { base, isBusy -> base to isBusy },
        latestFlow
    ) { (base, isBusy), latest ->
        val template = base.templates.firstOrNull { it.type == base.type }
        val current = base.current?.takeIf { it.type == base.type }
        val preview = template?.let {
            TemplateRenderer.render(it, current?.code ?: EXAMPLE_CODE)
        }
        DeliverUiState(
            type = base.type,
            unusedA = count(base.counts, CardType.A, CardStatus.UNUSED),
            generatedA = count(base.counts, CardType.A, CardStatus.GENERATED),
            shippedA = count(base.counts, CardType.A, CardStatus.SHIPPED),
            unusedB = count(base.counts, CardType.B, CardStatus.UNUSED),
            generatedB = count(base.counts, CardType.B, CardStatus.GENERATED),
            shippedB = count(base.counts, CardType.B, CardStatus.SHIPPED),
            preview = preview,
            currentRecord = current,
            latestRecord = latest,
            busy = isBusy
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DeliverUiState())

    fun selectType(type: String) {
        val normalized = CardType.from(type)
        if (typeFlow.value == normalized) return
        prefs.selectedType = normalized
        currentRecord.value = null
        typeFlow.value = normalized
    }

    fun generate() {
        if (busy.value) return
        val type = typeFlow.value
        viewModelScope.launch {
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
