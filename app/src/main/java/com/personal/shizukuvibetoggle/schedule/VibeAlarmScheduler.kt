package com.personal.shizukuvibetoggle.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.personal.shizukuvibetoggle.data.VibePrefsStore
import com.personal.shizukuvibetoggle.model.ScheduleAction

data class ScheduledAlarmResult(
    val triggerAtEpochMs: Long,
    val isExact: Boolean,
)

/**
 * Manages simple one-shot AlarmManager schedules (no 24h resident service).
 */
class VibeAlarmScheduler(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val alarmManager = appContext.getSystemService(AlarmManager::class.java)

    fun canScheduleExactAlarms(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun scheduleOneShot(
        action: ScheduleAction,
        hour: Int,
        minute: Int,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): ScheduledAlarmResult {
        val triggerAtMs = ScheduleTimeCalculator.computeNextTriggerEpochMs(
            hour = hour,
            minute = minute,
            nowEpochMs = nowEpochMs,
        )
        val exact = scheduleAt(action, triggerAtMs)
        return ScheduledAlarmResult(
            triggerAtEpochMs = triggerAtMs,
            isExact = exact,
        )
    }

    fun scheduleAt(action: ScheduleAction, triggerAtEpochMs: Long): Boolean {
        val pendingIntent = buildPendingIntent(action)
        val exact = canScheduleExactAlarms()
        if (exact) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtEpochMs,
                pendingIntent,
            )
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtEpochMs,
                pendingIntent,
            )
        }
        return exact
    }

    fun cancel(action: ScheduleAction) {
        val intent = buildIntent(action)
        val existing = PendingIntent.getBroadcast(
            appContext,
            requestCodeFor(action),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (existing != null) {
            alarmManager.cancel(existing)
            existing.cancel()
        }
    }

    fun rearmPendingAlarms(store: VibePrefsStore, nowEpochMs: Long = System.currentTimeMillis()) {
        val config = store.getScheduleConfig()
        var updated = config

        if (config.offEnabled) {
            val ts = config.offTriggerAtEpochMs
            if (ts != null && ts > nowEpochMs) {
                scheduleAt(ScheduleAction.APPLY_OFF, ts)
            } else {
                updated = updated.copy(offEnabled = false, offTriggerAtEpochMs = null)
            }
        }
        if (config.onEnabled) {
            val ts = config.onTriggerAtEpochMs
            if (ts != null && ts > nowEpochMs) {
                scheduleAt(ScheduleAction.APPLY_ON, ts)
            } else {
                updated = updated.copy(onEnabled = false, onTriggerAtEpochMs = null)
            }
        }

        if (updated != config) {
            store.saveScheduleConfig(updated)
        }
    }

    private fun buildPendingIntent(action: ScheduleAction): PendingIntent {
        return PendingIntent.getBroadcast(
            appContext,
            requestCodeFor(action),
            buildIntent(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildIntent(action: ScheduleAction): Intent {
        return Intent(appContext, VibeScheduleReceiver::class.java).apply {
            this.action = ACTION_TRIGGER_VIBE_SCHEDULE
            putExtra(EXTRA_SCHEDULE_ACTION, action.actionId)
        }
    }

    private fun requestCodeFor(action: ScheduleAction): Int = when (action) {
        ScheduleAction.APPLY_OFF -> REQUEST_CODE_OFF
        ScheduleAction.APPLY_ON -> REQUEST_CODE_ON
    }

    companion object {
        const val ACTION_TRIGGER_VIBE_SCHEDULE =
            "com.personal.shizukuvibetoggle.action.TRIGGER_VIBE_SCHEDULE"
        const val EXTRA_SCHEDULE_ACTION = "extra_schedule_action"
        private const val REQUEST_CODE_OFF = 2001
        private const val REQUEST_CODE_ON = 2002
    }
}
