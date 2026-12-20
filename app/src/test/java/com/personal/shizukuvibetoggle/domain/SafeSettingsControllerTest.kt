package com.personal.shizukuvibetoggle.domain

import com.personal.shizukuvibetoggle.model.OriginalValueBackup
import com.personal.shizukuvibetoggle.model.SettingsNamespace
import com.personal.shizukuvibetoggle.model.SettingsSnapshot
import com.personal.shizukuvibetoggle.model.TargetSettingConfig
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeSettingsControllerTest {

    private class FakeSettingsGateway : SettingsGateway {
        val values = mutableMapOf<Pair<SettingsNamespace, String>, String>()

        override suspend fun listAll(): Result<SettingsSnapshot> = Result.success(
            SettingsSnapshot(capturedAtEpochMs = 0L),
        )

        override suspend fun getValue(
            namespace: SettingsNamespace,
            key: String,
        ): Result<String?> = Result.success(values[namespace to key])

        override suspend fun putValue(
            namespace: SettingsNamespace,
            key: String,
            value: String,
        ): Result<Unit> {
            values[namespace to key] = value
            return Result.success(Unit)
        }

        override suspend fun deleteValue(
            namespace: SettingsNamespace,
            key: String,
        ): Result<Unit> {
            values.remove(namespace to key)
            return Result.success(Unit)
        }
    }

    private class InMemoryBackupRepository : BackupRepository {
        private var backup: OriginalValueBackup? = null
        override fun getBackup(): OriginalValueBackup? = backup
        override fun saveBackup(backup: OriginalValueBackup) {
            this.backup = backup
        }
        override fun clearBackup() {
            backup = null
        }
    }

    @Test
    fun toggleTarget_backsUpOriginalOnceAndPreservesItAcrossMultipleToggles() = runTest {
        val gateway = FakeSettingsGateway()
        gateway.values[SettingsNamespace.SYSTEM to "haptic_feedback_enabled"] = "1"
        val backupRepo = InMemoryBackupRepository()
        val controller = SafeSettingsController(gateway, backupRepo, clock = { 12345L })
        val config = TargetSettingConfig(
            namespace = SettingsNamespace.SYSTEM,
            key = "haptic_feedback_enabled",
            onValue = "1",
            offValue = "0",
        )

        // First toggle: 1 -> 0, backup should capture "1"
        val first = controller.toggleTarget(config).getOrThrow()
        assertEquals("0", first.appliedValue)
        assertFalse(first.appliedAsOn == true)
        assertEquals("0", gateway.values[SettingsNamespace.SYSTEM to "haptic_feedback_enabled"])
        assertEquals("1", backupRepo.getBackup()?.originalValue)

        // Second toggle: 0 -> 1, original backup remains "1"
        val second = controller.toggleTarget(config).getOrThrow()
        assertEquals("1", second.appliedValue)
        assertTrue(second.appliedAsOn == true)
        assertEquals("1", backupRepo.getBackup()?.originalValue)

        // Third toggle back to 0, then restore original -> returns to "1"
        controller.toggleTarget(config).getOrThrow()
        assertEquals("0", gateway.values[SettingsNamespace.SYSTEM to "haptic_feedback_enabled"])

        val restored = controller.restoreOriginal().getOrThrow()
        assertEquals("1", restored.appliedValue)
        assertEquals("1", gateway.values[SettingsNamespace.SYSTEM to "haptic_feedback_enabled"])
    }

    @Test
    fun restoreOriginal_deletesKeyWhenOriginallyUnset() = runTest {
        val gateway = FakeSettingsGateway()
        val backupRepo = InMemoryBackupRepository()
        val controller = SafeSettingsController(gateway, backupRepo, clock = { 999L })

        // Key initially absent -> apply "1"
        controller.applyValue(SettingsNamespace.SYSTEM, "custom_vibe_key", "1").getOrThrow()
        assertEquals("1", gateway.values[SettingsNamespace.SYSTEM to "custom_vibe_key"])
        assertNull(backupRepo.getBackup()?.originalValue)

        // Restore -> deletes key
        val restored = controller.restoreOriginal().getOrThrow()
        assertNull(restored.appliedValue)
        assertFalse(gateway.values.containsKey(SettingsNamespace.SYSTEM to "custom_vibe_key"))
    }
}
