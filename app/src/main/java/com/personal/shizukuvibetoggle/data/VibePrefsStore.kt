package com.personal.shizukuvibetoggle.data

import android.content.Context
import com.personal.shizukuvibetoggle.domain.BackupRepository
import com.personal.shizukuvibetoggle.model.AutomationRule
import com.personal.shizukuvibetoggle.model.ExecutionLogEntry
import com.personal.shizukuvibetoggle.model.LegacyScheduleConfig
import com.personal.shizukuvibetoggle.model.OriginalValueBackup
import com.personal.shizukuvibetoggle.model.RuleAction
import com.personal.shizukuvibetoggle.model.SettingsSnapshot
import com.personal.shizukuvibetoggle.model.TargetSettingConfig
import com.personal.shizukuvibetoggle.model.WriteMethodMode
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Local-only persistence for target key settings, original-value backup,
 * multi-rule automation list, execution logs, and captured settings snapshots.
 */
class VibePrefsStore(
    context: Context,
) : BackupRepository {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun getTargetConfig(): TargetSettingConfig {
        val raw = prefs.getString(KEY_TARGET_CONFIG, null) ?: return TargetSettingConfig()
        return runCatching { json.decodeFromString<TargetSettingConfig>(raw) }
            .getOrDefault(TargetSettingConfig())
    }

    fun saveTargetConfig(config: TargetSettingConfig) {
        prefs.edit().putString(KEY_TARGET_CONFIG, json.encodeToString(config)).apply()
    }

    override fun getBackup(): OriginalValueBackup? {
        val raw = prefs.getString(KEY_ORIGINAL_BACKUP, null) ?: return null
        return runCatching { json.decodeFromString<OriginalValueBackup>(raw) }.getOrNull()
    }

    override fun saveBackup(backup: OriginalValueBackup) {
        prefs.edit().putString(KEY_ORIGINAL_BACKUP, json.encodeToString(backup)).apply()
    }

    override fun clearBackup() {
        prefs.edit().remove(KEY_ORIGINAL_BACKUP).apply()
    }

    fun getAutomationRules(): List<AutomationRule> {
        val raw = prefs.getString(KEY_AUTOMATION_RULES, null)
        if (raw != null) {
            return runCatching { json.decodeFromString<List<AutomationRule>>(raw) }
                .getOrDefault(emptyList())
        }

        // One-time migration from legacy v1.0/v1.1 simple off/on schedule if present
        val legacyRaw = prefs.getString(KEY_LEGACY_SCHEDULE_CONFIG, null) ?: return emptyList()
        val legacy = runCatching { json.decodeFromString<LegacyScheduleConfig>(legacyRaw) }.getOrNull()
            ?: return emptyList()
        val migrated = buildList {
            if (legacy.offEnabled || legacy.offHour != 23 || legacy.offMinute != 0) {
                add(
                    AutomationRule(
                        name = "夜間OFF (移行)",
                        enabled = legacy.offEnabled,
                        action = RuleAction.APPLY_OFF,
                        hour = legacy.offHour,
                        minute = legacy.offMinute,
                        repeatDays = emptySet(),
                        nextTriggerAtEpochMs = legacy.offTriggerAtEpochMs,
                    ),
                )
            }
            if (legacy.onEnabled || legacy.onHour != 7 || legacy.onMinute != 0) {
                add(
                    AutomationRule(
                        name = "朝ON復帰 (移行)",
                        enabled = legacy.onEnabled,
                        action = RuleAction.APPLY_ON,
                        hour = legacy.onHour,
                        minute = legacy.onMinute,
                        repeatDays = emptySet(),
                        nextTriggerAtEpochMs = legacy.onTriggerAtEpochMs,
                    ),
                )
            }
        }
        saveAutomationRules(migrated)
        return migrated
    }

    fun saveAutomationRules(rules: List<AutomationRule>) {
        prefs.edit().putString(KEY_AUTOMATION_RULES, json.encodeToString(rules)).apply()
    }

    fun getLastKnownValue(): String? {
        if (!prefs.contains(KEY_LAST_KNOWN_VALUE)) return null
        return prefs.getString(KEY_LAST_KNOWN_VALUE, null)
    }

    fun saveLastKnownValue(value: String?) {
        if (value == null) {
            prefs.edit().remove(KEY_LAST_KNOWN_VALUE).apply()
        } else {
            prefs.edit().putString(KEY_LAST_KNOWN_VALUE, value).apply()
        }
    }

    fun getWriteMethodMode(): WriteMethodMode {
        val raw = prefs.getString(KEY_WRITE_METHOD_MODE, null) ?: return WriteMethodMode.SHIZUKU_ONLY
        if (raw == "SYSTEM_ONLY") return WriteMethodMode.WRITE_SECURE_SETTINGS_ONLY
        return runCatching { WriteMethodMode.valueOf(raw) }.getOrDefault(WriteMethodMode.SHIZUKU_ONLY)
    }

    fun saveWriteMethodMode(mode: WriteMethodMode) {
        prefs.edit().putString(KEY_WRITE_METHOD_MODE, mode.name).apply()
    }

    fun getExecutionLogs(): List<ExecutionLogEntry> {
        val raw = prefs.getString(KEY_EXECUTION_LOGS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<ExecutionLogEntry>>(raw) }
            .getOrDefault(emptyList())
    }

    fun appendExecutionLog(entry: ExecutionLogEntry): List<ExecutionLogEntry> {
        val updated = (listOf(entry) + getExecutionLogs()).take(MAX_PERSISTED_LOGS)
        prefs.edit().putString(KEY_EXECUTION_LOGS, json.encodeToString(updated)).apply()
        return updated
    }

    fun clearExecutionLogs() {
        prefs.edit().remove(KEY_EXECUTION_LOGS).apply()
    }

    fun loadSnapshot(slot: Int): SettingsSnapshot? {
        val file = snapshotFile(slot)
        if (!file.exists()) return null
        return runCatching {
            json.decodeFromString<SettingsSnapshot>(file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    fun saveSnapshot(slot: Int, snapshot: SettingsSnapshot) {
        val file = snapshotFile(slot)
        val tmpFile = File(appContext.filesDir, "${file.name}.tmp")
        tmpFile.writeText(json.encodeToString(snapshot), Charsets.UTF_8)
        if (!tmpFile.renameTo(file)) {
            file.writeText(tmpFile.readText(Charsets.UTF_8), Charsets.UTF_8)
            tmpFile.delete()
        }
    }

    fun clearSnapshots() {
        snapshotFile(1).delete()
        snapshotFile(2).delete()
    }

    private fun snapshotFile(slot: Int): File {
        require(slot == 1 || slot == 2) { "Snapshot slot must be 1 or 2" }
        return File(appContext.filesDir, "settings_snapshot_$slot.json")
    }

    companion object {
        private const val PREFS_NAME = "shizuku_vibe_toggle_prefs"
        private const val KEY_TARGET_CONFIG = "target_config_json"
        private const val KEY_ORIGINAL_BACKUP = "original_backup_json"
        private const val KEY_LEGACY_SCHEDULE_CONFIG = "schedule_config_json"
        private const val KEY_AUTOMATION_RULES = "automation_rules_json"
        private const val KEY_LAST_KNOWN_VALUE = "last_known_value"
        private const val KEY_WRITE_METHOD_MODE = "write_method_mode"
        private const val KEY_EXECUTION_LOGS = "execution_logs_json"
        private const val MAX_PERSISTED_LOGS = 30
    }
}
