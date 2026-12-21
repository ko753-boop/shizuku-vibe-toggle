package com.personal.shizukuvibetoggle.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.personal.shizukuvibetoggle.data.VibePrefsStore
import com.personal.shizukuvibetoggle.model.AutomationRule

data class ScheduledAlarmResult(
    val triggerAtEpochMs: Long,
    val isExact: Boolean,
)

/**
 * Schedules and cancels AlarmManager triggers for multiple automation rules (no 24h resident service).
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

    fun scheduleRule(
        rule: AutomationRule,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): ScheduledAlarmResult {
        val triggerAtMs = ScheduleTimeCalculator.computeNextTriggerEpochMs(
            hour = rule.hour,
            minute = rule.minute,
            nowEpochMs = nowEpochMs,
            repeatDays = rule.repeatDays,
        )
        val exact = scheduleAt(rule.id, triggerAtMs)
        return ScheduledAlarmResult(
            triggerAtEpochMs = triggerAtMs,
            isExact = exact,
        )
    }

    fun scheduleAt(ruleId: String, triggerAtEpochMs: Long): Boolean {
        val pendingIntent = buildPendingIntent(ruleId)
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

    fun cancelRule(ruleId: String) {
        val intent = buildIntent(ruleId)
        val existing = PendingIntent.getBroadcast(
            appContext,
            requestCodeFor(ruleId),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (existing != null) {
            alarmManager.cancel(existing)
            existing.cancel()
        }
    }

    fun rescheduleAllEnabledRules(
        store: VibePrefsStore,
        nowEpochMs: Long = System.currentTimeMillis(),
    ) {
        val rules = store.getAutomationRules()
        var changed = false
        val updated = rules.map { rule ->
            if (!rule.enabled) {
                rule
            } else if (rule.isRepeating) {
                val scheduled = scheduleRule(rule, nowEpochMs)
                changed = true
                rule.copy(nextTriggerAtEpochMs = scheduled.triggerAtEpochMs)
            } else {
                val ts = rule.nextTriggerAtEpochMs
                if (ts != null && ts > nowEpochMs) {
                    scheduleAt(rule.id, ts)
                    rule
                } else {
                    changed = true
                    rule.copy(enabled = false, nextTriggerAtEpochMs = null)
                }
            }
        }
        if (changed) {
            store.saveAutomationRules(updated)
        }
    }

    private fun buildPendingIntent(ruleId: String): PendingIntent {
        return PendingIntent.getBroadcast(
            appContext,
            requestCodeFor(ruleId),
            buildIntent(ruleId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildIntent(ruleId: String): Intent {
        return Intent(appContext, VibeScheduleReceiver::class.java).apply {
            action = ACTION_TRIGGER_AUTOMATION_RULE
            putExtra(EXTRA_RULE_ID, ruleId)
        }
    }

    private fun requestCodeFor(ruleId: String): Int =
        3000 + (ruleId.hashCode() and 0x7FFFFFFF) % 1_000_000

    companion object {
        const val ACTION_TRIGGER_AUTOMATION_RULE =
            "com.personal.shizukuvibetoggle.action.TRIGGER_AUTOMATION_RULE"
        const val EXTRA_RULE_ID = "extra_rule_id"
    }
}
