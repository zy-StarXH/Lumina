package com.lumina.captions

import android.app.Application
import com.lumina.captions.di.AppContainer
import com.lumina.captions.util.NotificationHelper

class LuminaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannels(this)
        container = AppContainer(this)
        container.bootstrap()
    }
}
