package com.example.cardmanager.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.cardmanager.CardManagerApp
import com.example.cardmanager.R
import com.example.cardmanager.data.CardTemplate
import com.example.cardmanager.data.CardType
import com.example.cardmanager.repository.CardRepository
import com.example.cardmanager.util.AppPrefs
import com.example.cardmanager.util.Defaults
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class TemplateViewModel(app: Application) : AndroidViewModel(app) {

    private val repository: CardRepository = (app as CardManagerApp).repository
    private val prefs: AppPrefs = (app as CardManagerApp).prefs

    private val _type = MutableStateFlow(prefs.selectedType)
    val type = _type.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events = _events.asSharedFlow()

    fun selectType(type: String) {
        val normalized = CardType.from(type)
        prefs.selectedType = normalized
        _type.value = normalized
    }

    suspend fun load(type: String = _type.value): CardTemplate? = repository.templateFor(type)

    fun save(type: String, name: String, content: String, tutorialUrl: String, disclaimer: String) {
        viewModelScope.launch {
            repository.saveTemplate(type, name, content, tutorialUrl, disclaimer)
            val savedType = getApplication<Application>().getString(
                R.string.template_saved_type,
                prefs.typeName(type)
            )
            _events.emit(savedType)
        }
    }

    fun defaultTemplate(type: String = _type.value): CardTemplate = Defaults.template(type)
}
