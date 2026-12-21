package com.personal.shizukuvibetoggle.model

import kotlinx.serialization.Serializable
import java.util.UUID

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

/** Legacy v1.0/v1.1 simple schedule config kept only for one-time migration to AutomationRule list. */
@Serializable
data class LegacyScheduleConfig(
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

@Serializable
enum class RuleAction(val label: String) {
    APPLY_OFF("OFF値を適用"),
    APPLY_ON("ON値を適用"),
    RESTORE_ORIGINAL("元値へ復元"),
}

@Serializable
enum class ChargingCondition(val label: String) {
    ANY("問わない"),
    CHARGING_ONLY("充電中のみ"),
    NOT_CHARGING_ONLY("非充電時のみ"),
}

@Serializable
enum class WifiCondition(val label: String) {
    ANY("問わない"),
    CONNECTED_ONLY("接続中のみ"),
    DISCONNECTED_ONLY("非接続時のみ"),
}

@Serializable
enum class ScreenCondition(val label: String) {
    ANY("問わない"),
    SCREEN_OFF_ONLY("画面消灯中のみ"),
}

@Serializable
data class RuleGuardConfig(
    val chargingCondition: ChargingCondition = ChargingCondition.ANY,
    val wifiCondition: WifiCondition = WifiCondition.ANY,
    val requiredSsid: String = "",
    val screenCondition: ScreenCondition = ScreenCondition.ANY,
    val requireDeviceStill: Boolean = false,
) {
    fun hasAnyCondition(): Boolean =
        chargingCondition != ChargingCondition.ANY ||
            wifiCondition != WifiCondition.ANY ||
            requiredSsid.isNotBlank() ||
            screenCondition != ScreenCondition.ANY ||
            requireDeviceStill

    fun summaryLabels(): List<String> = buildList {
        if (chargingCondition != ChargingCondition.ANY) add("充電:${chargingCondition.label}")
        if (wifiCondition != WifiCondition.ANY) add("Wi-Fi:${wifiCondition.label}")
        if (requiredSsid.isNotBlank()) add("SSID:${requiredSsid.trim()}")
        if (screenCondition != ScreenCondition.ANY) add(screenCondition.label)
        if (requireDeviceStill) add("静止判定")
    }
}

@Serializable
data class AutomationRule(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val enabled: Boolean = true,
    val action: RuleAction = RuleAction.APPLY_OFF,
    val hour: Int = 23,
    val minute: Int = 0,
    /** ISO DayOfWeek values 1 (Mon) .. 7 (Sun). Empty means one-shot. */
    val repeatDays: Set<Int> = emptySet(),
    val nextTriggerAtEpochMs: Long? = null,
    val guard: RuleGuardConfig = RuleGuardConfig(),
    val lastRunSummary: String? = null,
    val lastRunEpochMs: Long? = null,
) {
    val isRepeating: Boolean
        get() = repeatDays.isNotEmpty()

    fun displayName(): String = name.trim().ifEmpty { action.label }

    fun repeatSummary(): String {
        val sorted = repeatDays.filter { it in 1..7 }.toSet()
        return when (sorted) {
            emptySet<Int>() -> "単発"
            ALL_DAYS -> "毎日"
            WEEKDAYS -> "平日"
            WEEKENDS -> "週末"
            else -> sorted.sorted().joinToString("・") { dayLabel(it) }
        }
    }

    companion object {
        val ALL_DAYS: Set<Int> = setOf(1, 2, 3, 4, 5, 6, 7)
        val WEEKDAYS: Set<Int> = setOf(1, 2, 3, 4, 5)
        val WEEKENDS: Set<Int> = setOf(6, 7)

        fun dayLabel(isoDay: Int): String = when (isoDay) {
            1 -> "月"
            2 -> "火"
            3 -> "水"
            4 -> "木"
            5 -> "金"
            6 -> "土"
            7 -> "日"
            else -> "?"
        }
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
    SHIZUKU_ONLY(
        shortLabel = "Shizuku のみ (推奨)",
        description = "Shizuku UserService (UID 2000) 経由で読み書きします。Galaxy Z Fold 7 / One UI 8 の VIB_FEEDBACK_MAGNITUDE は Shizuku が必須です。",
    ),
    AUTO(
        shortLabel = "自動 (直接試行→Shizuku)",
        description = "WRITE_SECURE_SETTINGS 許可済みなら直接書込を試行し、OS にブロックされた場合は Shizuku へフォールバックします。",
    ),
    WRITE_SECURE_SETTINGS_ONLY(
        shortLabel = "直接書込のみ (検証用)",
        description = "検証用: Shizuku を使わず Settings.System.putInt 等を直接実行します（Galaxy Z Fold 7 / One UI 8 の VIB_FEEDBACK_MAGNITUDE では OS 側でブロックされます）。",
    ),
}

enum class ExecutionBackend(val label: String) {
    WRITE_SECURE_SETTINGS("WRITE_SECURE_SETTINGS"),
    SHIZUKU("Shizuku"),
}

@Serializable
data class ExecutionLogEntry(
    val timestampEpochMs: Long,
    val isError: Boolean,
    val backendLabel: String,
    val message: String,
)
