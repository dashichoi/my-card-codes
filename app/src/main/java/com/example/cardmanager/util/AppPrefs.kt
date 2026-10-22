package com.example.cardmanager.util

import android.content.Context
import com.example.cardmanager.data.CardType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 记住上次选择的类型、类型显示名。发货、库存、历史、模板共用。 */
class AppPrefs(context: Context) {

    private val sp = context.applicationContext.getSharedPreferences("cardmanager", Context.MODE_PRIVATE)

    private val _namesChanged = MutableStateFlow(0L)

    /** 类型名变化时通知各页面重新渲染标签，避免重建 Activity 丢掉未保存的编辑。 */
    val namesChanged: StateFlow<Long> = _namesChanged.asStateFlow()

    var selectedType: String
        get() = CardType.from(sp.getString(KEY_TYPE, CardType.A))
        set(value) {
            sp.edit().putString(KEY_TYPE, CardType.from(value)).apply()
        }

    /**
     * 自定义类型名，例如把 A、B 改成「月卡」「季卡」。
     * 数据库里仍然用 A/B 作为稳定标识，改名字不影响已有卡密和历史。
     */
    fun typeName(type: String): String {
        val key = CardType.from(type)
        return sp.getString(nameKey(key), null)?.trim()?.takeIf { it.isNotEmpty() }
            ?: "类型 $key"
    }

    fun setTypeName(type: String, name: String) {
        val key = CardType.from(type)
        val value = name.trim()
        sp.edit().apply {
            if (value.isEmpty()) remove(nameKey(key)) else putString(nameKey(key), value)
        }.apply()
        _namesChanged.value = System.currentTimeMillis()
    }

    private fun nameKey(type: String) = "$KEY_NAME_PREFIX$type"

    private companion object {
        const val KEY_TYPE = "selected_type"
        const val KEY_NAME_PREFIX = "type_name_"
    }
}
