package com.personal.shizukuvibetoggle.model

import kotlinx.serialization.Serializable

@Serializable
enum class SettingsNamespace(
    val cliName: String,
    val label: String,
) {
    SYSTEM("system", "system"),
    SECURE("secure", "secure"),
    GLOBAL("global", "global");

    companion object {
        fun fromCliName(name: String): SettingsNamespace? =
            entries.firstOrNull { it.cliName.equals(name.trim(), ignoreCase = true) }
    }
}

@Serializable
data class SettingsSnapshot(
    val capturedAtEpochMs: Long,
    val system: Map<String, String> = emptyMap(),
    val secure: Map<String, String> = emptyMap(),
    val global: Map<String, String> = emptyMap(),
) {
    fun entriesFor(namespace: SettingsNamespace): Map<String, String> = when (namespace) {
        SettingsNamespace.SYSTEM -> system
        SettingsNamespace.SECURE -> secure
        SettingsNamespace.GLOBAL -> global
    }

    val totalCount: Int
        get() = system.size + secure.size + global.size
}

enum class DiffChangeType(val label: String) {
    MODIFIED("変更"),
    ADDED("追加"),
    REMOVED("削除"),
}

data class SettingDiffEntry(
    val namespace: SettingsNamespace,
    val key: String,
    val beforeValue: String?,
    val afterValue: String?,
    val changeType: DiffChangeType,
)

data class SnapshotSettingEntry(
    val namespace: SettingsNamespace,
    val key: String,
    val value: String,
)

@Serializable
data class TargetSettingConfig(
    val namespace: SettingsNamespace = SettingsNamespace.SYSTEM,
    val key: String = "",
    val onValue: String = "1",
    val offValue: String = "0",
) {
    fun isConfigured(): Boolean =
        key.isNotBlank() && onValue.isNotBlank() && offValue.isNotBlank()

    fun isCurrentlyOn(currentValue: String?): Boolean? = when {
        currentValue == null -> null
        currentValue == onValue -> true
        currentValue == offValue -> false
        else -> null
    }

    /**
     * Returns pair of (targetIsOn, targetValue).
     * If current value matches onValue, toggles to OFF; otherwise toggles to ON.
     */
    fun nextToggleTarget(currentValue: String?): Pair<Boolean, String> {
        return if (currentValue == onValue) {
            false to offValue
        } else {
            true to onValue
        }
    }
}

@Serializable
data class OriginalValueBackup(
    val namespace: SettingsNamespace,
    val key: String,
    val originalValue: String?,
    val backedUpAtEpochMs: Long,
) {
    fun matches(namespace: SettingsNamespace, key: String): Boolean =
        this.namespace == namespace && this.key == key
}

@Serializable
data class ScheduleConfig(
    val offEnabled: Boolean = false,
    val offHour: Int = 23,
    val offMinute: Int = 0,
    val offTriggerAtEpochMs: Long? = null,
    val onEnabled: Boolean = false,
    val onHour: Int = 7,
    val onMinute: Int = 0,
    val onTriggerAtEpochMs: Long? = null,
    val lastExecutionSummary: String? = null,
    val lastExecutionEpochMs: Long? = null,
)

enum class ScheduleAction(val actionId: String, val label: String) {
    APPLY_OFF("apply_off", "OFF適用"),
    APPLY_ON("apply_on", "ON復帰");

    companion object {
        fun fromActionId(id: String?): ScheduleAction? =
            entries.firstOrNull { it.actionId == id }
    }
}

data class ShizukuStatus(
    val isShizukuInstalled: Boolean = false,
    val isBinderAlive: Boolean = false,
    val isPermissionGranted: Boolean = false,
    val uid: Int? = null,
    val apiVersion: Int? = null,
) {
    val isReady: Boolean
        get() = isBinderAlive && isPermissionGranted

    val privilegeLabel: String
        get() = when (uid) {
            0 -> "Root (UID 0)"
            2000 -> "ADB Shell (UID 2000)"
            null -> "-"
            else -> "UID $uid"
        }
}

@Serializable
enum class WriteMethodMode(
    val shortLabel: String,
    val description: String,
) {
    AUTO(
        shortLabel = "自動 (標準→Shizuku)",
        description = "system領域は標準権限(WRITE_SETTINGS)を優先し、失敗時はShizukuへ自動フォールバック",
    ),
    SYSTEM_ONLY(
        shortLabel = "標準権限のみ",
        description = "WRITE_SETTINGS のみで system 領域を読み書き (Shizuku不要テスト用)",
    ),
    SHIZUKU_ONLY(
        shortLabel = "Shizukuのみ",
        description = "常に Shizuku UserService 経由で読み書き",
    ),
}

enum class ExecutionBackend(val label: String) {
    DIRECT_SYSTEM("標準権限(WRITE_SETTINGS)"),
    SHIZUKU("Shizuku"),
}

data class ExecutionLogEntry(
    val timestampEpochMs: Long,
    val isError: Boolean,
    val backendLabel: String,
    val message: String,
)

