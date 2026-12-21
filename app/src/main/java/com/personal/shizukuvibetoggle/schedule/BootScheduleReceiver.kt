package com.personal.shizukuvibetoggle.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.personal.shizukuvibetoggle.data.VibePrefsStore

class BootScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val appContext = context.applicationContext
        VibeAlarmScheduler(appContext).rescheduleAllEnabledRules(VibePrefsStore(appContext))
    }
}
