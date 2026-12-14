package com.example

import android.app.Application
import com.example.apk.ApkExporter
import com.example.data.db.AppDatabase
import com.example.data.prefs.DevicePreferences
import com.example.data.repo.ChatRepository
import com.example.network.LocalHttpServer
import com.example.network.NetworkMonitor
import com.example.network.NsdDiscoveryManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MirsalApp : Application() {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database by lazy { AppDatabase.getInstance(this) }
    val repository by lazy { ChatRepository(this, database.chatDao()) }
    val preferences by lazy { DevicePreferences(this) }
    val apkExporter by lazy { ApkExporter(this) }
    val networkMonitor by lazy { NetworkMonitor(this) }
    val nsdManager by lazy { NsdDiscoveryManager(this) }
    val httpServer by lazy { LocalHttpServer(this, repository, apkExporter) }

    override fun onCreate() {
        super.onCreate()
        networkMonitor.startMonitoring()
        applicationScope.launch {
            repository.ensureDefaultWorkspaces()
        }
    }
}
