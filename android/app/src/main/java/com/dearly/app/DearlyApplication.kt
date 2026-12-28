package com.dearly.app

import android.app.Application
import com.dearly.app.service.DearlyNotifications
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class DearlyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DearlyNotifications.createChannels(this)
    }
}
