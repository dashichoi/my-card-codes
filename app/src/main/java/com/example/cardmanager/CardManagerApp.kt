package com.example.cardmanager

import android.app.Application
import com.example.cardmanager.data.AppDatabase
import com.example.cardmanager.repository.CardRepository
import com.example.cardmanager.util.AppPrefs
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

    override fun onCreate() {
        super.onCreate()
        // 首次启动：建默认类型/模板；老版本存在 SharedPreferences 里的类型名迁移进库
        appScope.launch {
            runCatching {
                repository.ensureDefaultTypes { key -> prefs.legacyTypeName(key) }
                prefs.clearLegacyTypeNames()
                if (!prefs.demoDataAdded) {
                    repository.ensureDemoData()
                    prefs.demoDataAdded = true
                    prefs.notifyTypesChanged()
                }
            }
        }
    }
}
