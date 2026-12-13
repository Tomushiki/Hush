package com.margycode.hush

import android.app.Application
import com.margycode.hush.core.Repository
import com.margycode.hush.service.NotificationHelper

class HushApp : Application() {

    override fun onCreate() {
        super.onCreate()
        Repository.get(this)
        NotificationHelper.createChannels(this)
    }
}
