package com.personal.shizukuvibetoggle.data

import android.content.Context
import com.personal.shizukuvibetoggle.domain.BackupRepository
import com.personal.shizukuvibetoggle.model.OriginalValueBackup
import com.personal.shizukuvibetoggle.model.ScheduleConfig
import com.personal.shizukuvibetoggle.model.SettingsSnapshot
import com.personal.shizukuvibetoggle.model.TargetSettingConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Local-only persistence for target key settings, original-value backup,
 * one-shot alarm schedule, and captured settings snapshots.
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

    fun getScheduleConfig(): ScheduleConfig {
        val raw = prefs.getString(KEY_SCHEDULE_CONFIG, null) ?: return ScheduleConfig()
        return runCatching { json.decodeFromString<ScheduleConfig>(raw) }
            .getOrDefault(ScheduleConfig())
    }

    fun saveScheduleConfig(config: ScheduleConfig) {
        prefs.edit().putString(KEY_SCHEDULE_CONFIG, json.encodeToString(config)).apply()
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

    fun getWriteMethodMode(): com.personal.shizukuvibetoggle.model.WriteMethodMode {
        val raw = prefs.getString(KEY_WRITE_METHOD_MODE, null)
            ?: return com.personal.shizukuvibetoggle.model.WriteMethodMode.AUTO
        return runCatching {
            com.personal.shizukuvibetoggle.model.WriteMethodMode.valueOf(raw)
        }.getOrDefault(com.personal.shizukuvibetoggle.model.WriteMethodMode.AUTO)
    }

    fun saveWriteMethodMode(mode: com.personal.shizukuvibetoggle.model.WriteMethodMode) {
        prefs.edit().putString(KEY_WRITE_METHOD_MODE, mode.name).apply()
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
        private const val KEY_SCHEDULE_CONFIG = "schedule_config_json"
        private const val KEY_LAST_KNOWN_VALUE = "last_known_value"
        private const val KEY_WRITE_METHOD_MODE = "write_method_mode"
    }
}
