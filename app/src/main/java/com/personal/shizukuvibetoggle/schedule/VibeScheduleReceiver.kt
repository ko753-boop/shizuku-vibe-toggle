package com.personal.shizukuvibetoggle.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.personal.shizukuvibetoggle.data.AndroidSystemSettingsAccessor
import com.personal.shizukuvibetoggle.data.VibePrefsStore
import com.personal.shizukuvibetoggle.domain.HybridSettingsGateway
import com.personal.shizukuvibetoggle.domain.SafeSettingsController
import com.personal.shizukuvibetoggle.model.ExecutionLogEntry
import com.personal.shizukuvibetoggle.model.RuleAction
import com.personal.shizukuvibetoggle.shizuku.ShizukuSettingsGateway
import com.personal.shizukuvibetoggle.tile.VibeQuickTileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Receives AlarmManager broadcasts for automation rules, evaluates guard conditions,
 * reschedules repeating rules, and applies the target setting via HybridSettingsGateway.
 */
class VibeScheduleReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != VibeAlarmScheduler.ACTION_TRIGGER_AUTOMATION_RULE) return
        val ruleId = intent.getStringExtra(VibeAlarmScheduler.EXTRA_RULE_ID) ?: return

        val appContext = context.applicationContext
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            val shizukuGateway = ShizukuSettingsGateway(appContext)
            try {
                val store = VibePrefsStore(appContext)
                val scheduler = VibeAlarmScheduler(appContext)
                val rules = store.getAutomationRules()
                val rule = rules.firstOrNull { it.id == ruleId } ?: return@launch
                if (!rule.enabled) return@launch

                val now = System.currentTimeMillis()
                val nowLabel = ScheduleTimeCalculator.formatEpochDateTime(now)

                // Always update schedule state first so repeating rules keep firing even if skipped/failed
                val (nextEnabled, nextTriggerMs) = if (rule.isRepeating) {
                    val next = scheduler.scheduleRule(rule, nowEpochMs = now + 1000L)
                    true to next.triggerAtEpochMs
                } else {
                    false to null
                }

                // 1. Evaluate execution guard conditions
                val guardResult = runCatching {
                    RuleGuardEvaluator.evaluateOnDevice(appContext, rule.guard)
                }.getOrElse { err ->
                    GuardEvaluationResult(
                        passed = false,
                        failedReasons = listOf("条件判定エラー(${err.javaClass.simpleName}: ${err.message})"),
                    )
                }

                var isError = false
                var backendLabel = "ガード"
                val summary: String

                if (!guardResult.passed) {
                    summary = "[$nowLabel] ${rule.displayName()}: 条件不一致でスキップ (${guardResult.failureSummary()})"
                } else {
                    val target = store.getTargetConfig()
                    val hybridGateway = HybridSettingsGateway(
                        directAccessor = AndroidSystemSettingsAccessor(appContext),
                        shizukuGateway = shizukuGateway,
                        modeProvider = store::getWriteMethodMode,
                    )
                    val controller = SafeSettingsController(hybridGateway, store)

                    val result = when (rule.action) {
                        RuleAction.APPLY_OFF -> {
                            if (!target.isConfigured()) {
                                Result.failure(IllegalStateException("切替ターゲットキーが未設定です"))
                            } else {
                                controller.applyValue(
                                    namespace = target.namespace,
                                    key = target.key,
                                    newValue = target.offValue,
                                    appliedAsOn = false,
                                )
                            }
                        }

                        RuleAction.APPLY_ON -> {
                            if (!target.isConfigured()) {
                                Result.failure(IllegalStateException("切替ターゲットキーが未設定です"))
                            } else {
                                controller.applyValue(
                                    namespace = target.namespace,
                                    key = target.key,
                                    newValue = target.onValue,
                                    appliedAsOn = true,
                                )
                            }
                        }

                        RuleAction.RESTORE_ORIGINAL -> controller.restoreOriginal()
                    }

                    summary = result.fold(
                        onSuccess = { outcome ->
                            store.saveLastKnownValue(outcome.appliedValue)
                            VibeQuickTileService.requestTileUpdate(appContext)
                            backendLabel = outcome.backendSummary ?: store.getWriteMethodMode().shortLabel
                            "[$nowLabel] ${rule.displayName()}: ${rule.action.label}成功 (${outcome.message})"
                        },
                        onFailure = { err ->
                            isError = true
                            backendLabel = store.getWriteMethodMode().shortLabel
                            "[$nowLabel] ${rule.displayName()}: ${rule.action.label}失敗 (${err.javaClass.simpleName}: ${err.message ?: "不明なエラー"})"
                        },
                    )
                }

                // Persist updated rule state + append app-wide execution log
                val latestRules = store.getAutomationRules().map { item ->
                    if (item.id == ruleId) {
                        item.copy(
                            enabled = nextEnabled,
                            nextTriggerAtEpochMs = nextTriggerMs,
                            lastRunSummary = summary,
                            lastRunEpochMs = now,
                        )
                    } else {
                        item
                    }
                }
                store.saveAutomationRules(latestRules)
                store.appendExecutionLog(
                    ExecutionLogEntry(
                        timestampEpochMs = now,
                        isError = isError,
                        backendLabel = "自動:$backendLabel",
                        message = summary,
                    ),
                )
            } catch (t: Throwable) {
                runCatching {
                    val store = VibePrefsStore(appContext)
                    store.appendExecutionLog(
                        ExecutionLogEntry(
                            timestampEpochMs = System.currentTimeMillis(),
                            isError = true,
                            backendLabel = "自動:例外",
                            message = "${t.javaClass.simpleName}: ${t.message ?: "(no message)"}",
                        ),
                    )
                }
            } finally {
                shizukuGateway.releaseConnection()
                pendingResult.finish()
            }
        }
    }
}
