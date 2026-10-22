package com.example.cardmanager

import android.app.Application
import com.example.cardmanager.data.AppDatabase
import com.example.cardmanager.repository.CardRepository
import com.example.cardmanager.util.AppPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class CardManagerApp : Application() {

    val repository: CardRepository by lazy { CardRepository(AppDatabase.get(this)) }

    val prefs: AppPrefs by lazy { AppPrefs(this) }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // 首次启动（或恢复备份后缺少模板）时补齐默认模板，不覆盖已修改的内容
        appScope.launch {
            runCatching { repository.ensureDefaultTemplates() }
        }
    }
}
