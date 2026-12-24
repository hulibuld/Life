package com.hulibuld.healthhub

import android.app.Application
import com.hulibuld.healthhub.di.AppContainer
import com.hulibuld.healthhub.system.Reminders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class LifeApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Reminders.ensureChannel(this)
        appScope.launch {
            container.healthRepository.ensureSeeded()
            // Auto silent incremental sync on cold start if Xiaomi credentials are bound
            if (container.secureVault.hasXiaomiCredentials()) {
                container.healthRepository.syncFromXiaomi(days = 7)
            }
        }
    }
}
