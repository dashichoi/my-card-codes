package com.example.cardmanager.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.R
import com.example.cardmanager.data.CardTemplate
import com.example.cardmanager.data.CardTypeEntity
import com.example.cardmanager.repository.CardRepository
import com.example.cardmanager.util.AppPrefs
import com.example.cardmanager.util.Defaults
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TemplateUiState(
    val types: List<CardTypeEntity> = emptyList(),
    val type: String = ""
)

@OptIn(ExperimentalCoroutinesApi::class)
class TemplateViewModel(app: Application) : AndroidViewModel(app) {

    private val repository: CardRepository = (app as CardManagerApp).repository
    private val prefs: AppPrefs = (app as CardManagerApp).prefs

    private val requestedType = MutableStateFlow(prefs.selectedType)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    val uiState: StateFlow<TemplateUiState> = combine(
        repository.observeTypes(),
        requestedType
    ) { types, requested ->
        val valid = types.firstOrNull { it.key == requested }?.key
            ?: types.firstOrNull()?.key
            ?: ""
        if (valid.isNotEmpty() && valid != requested) prefs.selectedType = valid
        TemplateUiState(types, valid)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TemplateUiState())

    fun selectType(type: String) {
        prefs.selectedType = type
        requestedType.value = type
    }

    suspend fun load(type: String): CardTemplate? = repository.templateFor(type)

    fun save(type: String, name: String, content: String, tutorialUrl: String, disclaimer: String) {
        viewModelScope.launch {
            repository.saveTemplate(type, name, content, tutorialUrl, disclaimer)
            val typeName = uiState.value.types.firstOrNull { it.key == type }?.name ?: type
            _events.emit(
                getApplication<Application>().getString(R.string.template_saved_type, typeName)
            )
        }
    }

    fun defaultTemplate(type: String): CardTemplate {
        val name = uiState.value.types.firstOrNull { it.key == type }?.name ?: type
        return Defaults.template(type, name)
    }
}
