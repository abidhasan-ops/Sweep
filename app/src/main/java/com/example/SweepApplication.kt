package com.example

import android.app.Application
import com.example.service.MaintenanceWorker

class SweepApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        MaintenanceWorker.ensureChannel(this)
    }
}
