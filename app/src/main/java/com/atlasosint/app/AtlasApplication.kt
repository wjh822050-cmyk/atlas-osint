package com.atlasosint.app

import android.app.Application
import com.atlasosint.app.core.config.AtlasConfigStore
import com.atlasosint.app.core.logging.AtlasLogger
import com.atlasosint.app.core.logging.CrashRecorder
import com.atlasosint.app.core.network.ConnectivityMonitor

/**
 * Owns process-wide resources that must survive Activity recreation.
 * UI screens do not close shared database or network resources.
 */
class AtlasApplication : Application() {
    val evidenceStore: LocalEvidenceStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        LocalEvidenceStore(this)
    }
    val configStore: AtlasConfigStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        AtlasConfigStore(this)
    }
    lateinit var connectivityMonitor: ConnectivityMonitor
        private set

    override fun onCreate() {
        super.onCreate()
        AtlasLogger.initialize(this)
        CrashRecorder.install()
        connectivityMonitor = ConnectivityMonitor(this).apply { start() }
        AtlasLogger.info("application_started")
    }

    override fun onTerminate() {
        connectivityMonitor.stop()
        super.onTerminate()
    }
}
