package com.goldalert.app

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AlarmActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            ACTION_DISMISS_ALARM -> {
                context.getSystemService(NotificationManager::class.java)
                    ?.cancel(AlertService.NOTIFICATION_ID_ALARM)
                AlertService.dismissAlarm(context)
            }
            ACTION_STOP_SERVICE -> AlertService.stop(context)
        }
    }

    companion object {
        const val ACTION_DISMISS_ALARM = "com.goldalert.app.receiver.DISMISS_ALARM"
        const val ACTION_STOP_SERVICE = "com.goldalert.app.receiver.STOP_SERVICE"
    }
}
