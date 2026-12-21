package com.personal.shizukuvibetoggle.domain

import com.personal.shizukuvibetoggle.model.OriginalValueBackup
import com.personal.shizukuvibetoggle.model.SettingsNamespace
import com.personal.shizukuvibetoggle.model.SettingsSnapshot
import com.personal.shizukuvibetoggle.model.TargetSettingConfig

interface SettingsGateway {
    suspend fun listAll(): Result<SettingsSnapshot>
    suspend fun getValue(namespace: SettingsNamespace, key: String): Result<String?>
    suspend fun putValue(namespace: SettingsNamespace, key: String, value: String): Result<Unit>
    suspend fun deleteValue(namespace: SettingsNamespace, key: String): Result<Unit>
    fun lastExecutionSummary(): String? = null
}

interface BackupRepository {
    fun getBackup(): OriginalValueBackup?
    fun saveBackup(backup: OriginalValueBackup)
    fun clearBackup()
}

data class ApplyOutcome(
    val appliedValue: String?,
    val appliedAsOn: Boolean?,
    val backup: OriginalValueBackup?,
    val message: String,
    val backendSummary: String? = null,
)

/**
 * Coordinates safe read/backup/write/restore operations for a target setting key.
 * Always backs up the original value before modifying a key for the first time.
 */
class SafeSettingsController(
    private val gateway: SettingsGateway,
    private val backupRepository: BackupRepository,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    suspend fun applyValue(
        namespace: SettingsNamespace,
        key: String,
        newValue: String,
        appliedAsOn: Boolean? = null,
    ): Result<ApplyOutcome> {
        val cleanKey = key.trim()
        if (cleanKey.isEmpty() || cleanKey.any { it.isWhitespace() }) {
            return Result.failure(IllegalArgumentException("キー名が不正です"))
        }
        if (newValue.isBlank()) {
            return Result.failure(IllegalArgumentException("書き込む値が空です"))
        }

        val backup = ensureBackup(namespace, cleanKey).getOrElse {
            return Result.failure(it)
        }

        return gateway.putValue(namespace, cleanKey, newValue).map {
            val backend = gateway.lastExecutionSummary()
            val viaSuffix = backend?.let { " [$it]" } ?: ""
            ApplyOutcome(
                appliedValue = newValue,
                appliedAsOn = appliedAsOn,
                backup = backup,
                message = "${namespace.cliName}/$cleanKey を「$newValue」に変更しました$viaSuffix",
                backendSummary = backend,
            )
        }
    }

    suspend fun toggleTarget(config: TargetSettingConfig): Result<ApplyOutcome> {
        if (!config.isConfigured()) {
            return Result.failure(IllegalStateException("切替キーとON/OFFの値が設定されていません"))
        }
        val currentValue = gateway.getValue(config.namespace, config.key.trim()).getOrElse {
            return Result.failure(it)
        }
        val backup = ensureBackupWithKnownCurrent(config.namespace, config.key.trim(), currentValue)
        val (targetIsOn, targetValue) = config.nextToggleTarget(currentValue)

        return gateway.putValue(config.namespace, config.key.trim(), targetValue).map {
            val label = if (targetIsOn) "ON" else "OFF"
            val backend = gateway.lastExecutionSummary()
            val viaSuffix = backend?.let { " [$it]" } ?: ""
            ApplyOutcome(
                appliedValue = targetValue,
                appliedAsOn = targetIsOn,
                backup = backup,
                message = "$label へ切替 (${config.namespace.cliName}/${config.key} = $targetValue)$viaSuffix",
                backendSummary = backend,
            )
        }
    }

    suspend fun restoreOriginal(): Result<ApplyOutcome> {
        val backup = backupRepository.getBackup()
            ?: return Result.failure(IllegalStateException("復元できる元値バックアップがありません"))

        val writeResult = if (backup.originalValue == null) {
            gateway.deleteValue(backup.namespace, backup.key)
        } else {
            gateway.putValue(backup.namespace, backup.key, backup.originalValue)
        }

        return writeResult.map {
            val restoredLabel = backup.originalValue ?: "(未設定に削除)"
            val backend = gateway.lastExecutionSummary()
            val viaSuffix = backend?.let { " [$it]" } ?: ""
            ApplyOutcome(
                appliedValue = backup.originalValue,
                appliedAsOn = null,
                backup = backup,
                message = "元の値へ復元しました: ${backup.namespace.cliName}/${backup.key} = $restoredLabel$viaSuffix",
                backendSummary = backend,
            )
        }
    }

    private suspend fun ensureBackup(
        namespace: SettingsNamespace,
        key: String,
    ): Result<OriginalValueBackup> {
        val existing = backupRepository.getBackup()
        if (existing != null && existing.matches(namespace, key)) {
            return Result.success(existing)
        }
        val current = gateway.getValue(namespace, key).getOrElse {
            return Result.failure(it)
        }
        return Result.success(ensureBackupWithKnownCurrent(namespace, key, current))
    }

    private fun ensureBackupWithKnownCurrent(
        namespace: SettingsNamespace,
        key: String,
        currentValue: String?,
    ): OriginalValueBackup {
        val existing = backupRepository.getBackup()
        if (existing != null && existing.matches(namespace, key)) {
            return existing
        }
        val created = OriginalValueBackup(
            namespace = namespace,
            key = key,
            originalValue = currentValue,
            backedUpAtEpochMs = clock(),
        )
        backupRepository.saveBackup(created)
        return created
    }
}
