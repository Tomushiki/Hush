package com.margycode.hush.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.margycode.hush.core.Repository

class PackageChangeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        Repository.get(context).invalidateApps()
    }
}
