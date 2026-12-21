package com.personal.shizukuvibetoggle.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.personal.shizukuvibetoggle.data.AndroidSystemSettingsAccessor
import com.personal.shizukuvibetoggle.data.VibePrefsStore
import com.personal.shizukuvibetoggle.domain.HybridSettingsGateway
import com.personal.shizukuvibetoggle.domain.SafeSettingsController
import com.personal.shizukuvibetoggle.model.ScheduleAction
import com.personal.shizukuvibetoggle.shizuku.ShizukuSettingsGateway
import com.personal.shizukuvibetoggle.tile.VibeQuickTileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Receives one-shot AlarmManager broadcasts to apply the configured OFF or ON setting
 * via HybridSettingsGateway (WRITE_SETTINGS direct or Shizuku fallback).
 */
class VibeScheduleReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != VibeAlarmScheduler.ACTION_TRIGGER_VIBE_SCHEDULE) return
        val action = ScheduleAction.fromActionId(
            intent.getStringExtra(VibeAlarmScheduler.EXTRA_SCHEDULE_ACTION),
        ) ?: return

        val appContext = context.applicationContext
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            val shizukuGateway = ShizukuSettingsGateway(appContext)
            try {
                val store = VibePrefsStore(appContext)
                val target = store.getTargetConfig()
                val now = System.currentTimeMillis()
                val nowLabel = ScheduleTimeCalculator.formatEpochDateTime(now)

                // Single-shot reservation: mark this slot completed regardless of outcome.
                val currentSchedule = store.getScheduleConfig()
                val clearedSchedule = when (action) {
                    ScheduleAction.APPLY_OFF -> currentSchedule.copy(
                        offEnabled = false,
                        offTriggerAtEpochMs = null,
                    )
                    ScheduleAction.APPLY_ON -> currentSchedule.copy(
                        onEnabled = false,
                        onTriggerAtEpochMs = null,
                    )
                }

                val summary = if (!target.isConfigured()) {
                    "[$nowLabel] ${action.label}スキップ: 切替キー未設定"
                } else {
                    val valueToApply = when (action) {
                        ScheduleAction.APPLY_OFF -> target.offValue
                        ScheduleAction.APPLY_ON -> target.onValue
                    }
                    val hybridGateway = HybridSettingsGateway(
                        directAccessor = AndroidSystemSettingsAccessor(appContext),
                        shizukuGateway = shizukuGateway,
                        modeProvider = store::getWriteMethodMode,
                    )
                    val controller = SafeSettingsController(hybridGateway, store)
                    val result = controller.applyValue(
                        namespace = target.namespace,
                        key = target.key,
                        newValue = valueToApply,
                        appliedAsOn = action == ScheduleAction.APPLY_ON,
                    )
                    result.fold(
                        onSuccess = { outcome ->
                            store.saveLastKnownValue(outcome.appliedValue)
                            VibeQuickTileService.requestTileUpdate(appContext)
                            val via = outcome.backendSummary?.let { " [$it]" } ?: ""
                            "[$nowLabel] ${action.label}成功: ${target.namespace.cliName}/${target.key} = $valueToApply$via"
                        },
                        onFailure = { err ->
                            "[$nowLabel] ${action.label}失敗: ${err.javaClass.simpleName}: ${err.message ?: "不明なエラー"}"
                        },
                    )
                }

                store.saveScheduleConfig(
                    clearedSchedule.copy(
                        lastExecutionSummary = summary,
                        lastExecutionEpochMs = now,
                    ),
                )
            } finally {
                shizukuGateway.releaseConnection()
                pendingResult.finish()
            }
        }
    }
}
