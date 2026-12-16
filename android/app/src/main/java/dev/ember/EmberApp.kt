package dev.ember

import android.app.Application
import dev.ember.work.RefreshScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class EmberApp : Application() {
    lateinit var container: AppContainer
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            val minutes = container.serverStore.appSettings.first().refreshMinutes
            RefreshScheduler.schedulePeriodic(this@EmberApp, minutes, replace = false)
        }
    }
}
