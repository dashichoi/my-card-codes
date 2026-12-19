package com.example.cardmanager

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.example.cardmanager.data.AppDatabase
import com.example.cardmanager.repository.CardRepository
import com.example.cardmanager.util.AppPrefs
import com.example.cardmanager.util.DemoQuickData
import com.example.cardmanager.util.ImageStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CardManagerApp : Application() {

    val imageStore: ImageStore by lazy { ImageStore(this) }
    val repository: CardRepository by lazy { CardRepository(AppDatabase.get(this), imageStore) }

    val prefs: AppPrefs by lazy { AppPrefs(this) }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 应用用户选择的外观：0 跟随系统 / 1 浅色 / 2 深色。 */
    fun applyAppearance() {
        AppCompatDelegate.setDefaultNightMode(
            when (prefs.appearance) {
                1 -> AppCompatDelegate.MODE_NIGHT_NO
                2 -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
        )
    }

    override fun onCreate() {
        super.onCreate()
        applyAppearance()
        // 首次启动：建默认类型/模板；老版本存在 SharedPreferences 里的类型名迁移进库
        appScope.launch {
            runCatching {
                repository.ensureDefaultTypes { key -> prefs.legacyTypeName(key) }
                prefs.clearLegacyTypeNames()
                if (!prefs.demoDataAdded) {
                    val demoType = repository.ensureDemoData()
                    prefs.demoDataAdded = true
                    if (!prefs.hasSelectedType) prefs.selectedType = demoType
                    prefs.notifyTypesChanged()
                }
                if (!prefs.quickDemoAdded) {
                    runCatching {
                        repository.seedQuickSnippets(DemoQuickData.build(imageStore, System.currentTimeMillis()))
                    }.onSuccess { prefs.quickDemoAdded = true }
                }
            }
        }
    }
}
