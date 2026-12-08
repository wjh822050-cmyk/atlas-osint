package com.atlasosint.app

import android.app.Application
import com.google.firebase.FirebaseApp

class AtlasOsintApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        FirebaseApp.initializeApp(this)
        AppCheckInstaller.install(this)
    }
}
