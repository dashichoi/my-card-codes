package com.example.cardmanager.util

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 记住上次选择的类型 key。类型显示名存在 card_types 表里，由 CardRepository 管理。 */
class AppPrefs(context: Context) {

    private val sp = context.applicationContext.getSharedPreferences("cardmanager", Context.MODE_PRIVATE)

    private val _namesChanged = MutableStateFlow(0L)

    /** 类型变化（增删改名）时通知各页面刷新。 */
    val namesChanged: StateFlow<Long> = _namesChanged.asStateFlow()

    fun notifyTypesChanged() {
        _namesChanged.value = System.currentTimeMillis()
    }

    val hasSelectedType: Boolean
        get() = !sp.getString(KEY_TYPE, null).isNullOrBlank()

    val selectedTypeOrNull: String?
        get() = sp.getString(KEY_TYPE, null)?.takeIf { it.isNotBlank() }

    /** 上次选择的类型 key；可能指向已删除的类型，调用方需回退到列表第一个。 */
    var selectedType: String
        get() = selectedTypeOrNull ?: "A"
        set(value) {
            sp.edit().putString(KEY_TYPE, value).apply()
        }

    var demoDataAdded: Boolean
        get() = sp.getBoolean(KEY_DEMO_DATA, false)
        set(value) { sp.edit().putBoolean(KEY_DEMO_DATA, value).apply() }

    /** 0 = 跟随系统，1 = 浅色，2 = 深色。 */
    var appearance: Int
        get() = sp.getInt(KEY_APPEARANCE, 0)
        set(value) { sp.edit().putInt(KEY_APPEARANCE, value).apply() }

    var quickDemoAdded: Boolean
        get() = sp.getBoolean(KEY_QUICK_DEMO, false)
        set(value) { sp.edit().putBoolean(KEY_QUICK_DEMO, value).apply() }

    // ---------- 1.1.0 时代存在 SharedPreferences 里的类型名，仅用于一次性迁移 ----------

    fun legacyTypeName(type: String): String? =
        sp.getString("$KEY_NAME_PREFIX$type", null)?.trim()?.takeIf { it.isNotEmpty() }

    fun clearLegacyTypeNames() {
        sp.edit().apply {
            sp.all.keys.filter { it.startsWith(KEY_NAME_PREFIX) }.forEach { remove(it) }
        }.apply()
    }

    private companion object {
        const val KEY_TYPE = "selected_type"
        const val KEY_NAME_PREFIX = "type_name_"
        const val KEY_DEMO_DATA = "demo_data_added_124"
        const val KEY_APPEARANCE = "appearance_mode"
        const val KEY_QUICK_DEMO = "quick_demo_added_201"
    }
}
