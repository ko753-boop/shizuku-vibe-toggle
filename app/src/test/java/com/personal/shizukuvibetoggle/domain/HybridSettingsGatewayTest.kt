package com.personal.shizukuvibetoggle.domain

import com.personal.shizukuvibetoggle.model.ExecutionBackend
import com.personal.shizukuvibetoggle.model.OriginalValueBackup
import com.personal.shizukuvibetoggle.model.SettingsNamespace
import com.personal.shizukuvibetoggle.model.SettingsSnapshot
import com.personal.shizukuvibetoggle.model.TargetSettingConfig
import com.personal.shizukuvibetoggle.model.WriteMethodMode
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridSettingsGatewayTest {

    private class FakeDirectAccessor(
        var hasPermission: Boolean = true,
        var failWriteWith: Throwable? = null,
    ) : DirectSettingsAccessor {
        val store = mutableMapOf<Pair<SettingsNamespace, String>, String>()
        var putCalls = 0

        override fun hasWriteSecureSettings(): Boolean = hasPermission

        override fun getValue(namespace: SettingsNamespace, key: String): Result<String?> =
            Result.success(store[namespace to key])

        override fun putValue(namespace: SettingsNamespace, key: String, value: String): Result<Unit> {
            putCalls++
            failWriteWith?.let { return Result.failure(it) }
            if (!hasPermission) return Result.failure(SecurityException("WRITE_SECURE_SETTINGS not granted"))
            store[namespace to key] = value
            return Result.success(Unit)
        }

        override fun deleteValue(namespace: SettingsNamespace, key: String): Result<Unit> {
            failWriteWith?.let { return Result.failure(it) }
            if (!hasPermission) return Result.failure(SecurityException("WRITE_SECURE_SETTINGS not granted"))
            store.remove(namespace to key)
            return Result.success(Unit)
        }
    }

    private class FakeShizukuGateway(
        var failWith: Throwable? = null,
    ) : SettingsGateway {
        val store = mutableMapOf<Pair<SettingsNamespace, String>, String>()
        var putCalls = 0

        override suspend fun listAll(): Result<SettingsSnapshot> =
            Result.success(SettingsSnapshot(capturedAtEpochMs = 1L))

        override suspend fun getValue(namespace: SettingsNamespace, key: String): Result<String?> {
            failWith?.let { return Result.failure(it) }
            return Result.success(store[namespace to key])
        }

        override suspend fun putValue(namespace: SettingsNamespace, key: String, value: String): Result<Unit> {
            putCalls++
            failWith?.let { return Result.failure(it) }
            store[namespace to key] = value
            return Result.success(Unit)
        }

        override suspend fun deleteValue(namespace: SettingsNamespace, key: String): Result<Unit> {
            failWith?.let { return Result.failure(it) }
            store.remove(namespace to key)
            return Result.success(Unit)
        }
    }

    private class InMemoryBackupRepo : BackupRepository {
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
    fun autoMode_usesWriteSecureSettingsDirectlyWithoutCallingShizuku() = runTest {
        val direct = FakeDirectAccessor(hasPermission = true).apply {
            store[SettingsNamespace.SYSTEM to "VIB_FEEDBACK_MAGNITUDE"] = "2"
        }
        val shizuku = FakeShizukuGateway(failWith = IllegalStateException("Shizuku未起動"))
        val router = HybridSettingsGateway(direct, shizuku) { WriteMethodMode.AUTO }
        val controller = SafeSettingsController(router, InMemoryBackupRepo(), clock = { 100L })

        val config = TargetSettingConfig(
            namespace = SettingsNamespace.SYSTEM,
            key = "VIB_FEEDBACK_MAGNITUDE",
            onValue = "2",
            offValue = "0",
        )

        val outcome = controller.toggleTarget(config).getOrThrow()

        assertEquals("0", outcome.appliedValue)
        assertEquals("0", direct.store[SettingsNamespace.SYSTEM to "VIB_FEEDBACK_MAGNITUDE"])
        assertEquals(1, direct.putCalls)
        assertEquals(0, shizuku.putCalls)
        assertEquals(ExecutionBackend.WRITE_SECURE_SETTINGS, router.lastTrace?.backend)
    }

    @Test
    fun autoMode_fallsBackToShizukuWhenDirectThrowsIllegalArgumentException() = runTest {
        val direct = FakeDirectAccessor(
            hasPermission = true,
            failWriteWith = IllegalArgumentException("You cannot keep your settings in the secure settings."),
        )
        val shizuku = FakeShizukuGateway()
        val router = HybridSettingsGateway(direct, shizuku) { WriteMethodMode.AUTO }

        val result = router.putValue(SettingsNamespace.SYSTEM, "VIB_FEEDBACK_MAGNITUDE", "0")

        assertTrue(result.isSuccess)
        assertEquals(1, direct.putCalls)
        assertEquals(1, shizuku.putCalls)
        assertEquals("0", shizuku.store[SettingsNamespace.SYSTEM to "VIB_FEEDBACK_MAGNITUDE"])
        assertEquals(ExecutionBackend.SHIZUKU, router.lastTrace?.backend)
        assertTrue(router.lastTrace?.fallbackNote?.contains("IllegalArgumentException") == true)
    }

    @Test
    fun autoMode_fallsBackDirectlyToShizukuWhenPermissionNotGranted() = runTest {
        val direct = FakeDirectAccessor(hasPermission = false)
        val shizuku = FakeShizukuGateway()
        val router = HybridSettingsGateway(direct, shizuku) { WriteMethodMode.AUTO }

        val result = router.putValue(SettingsNamespace.SYSTEM, "VIB_FEEDBACK_MAGNITUDE", "0")

        assertTrue(result.isSuccess)
        assertEquals(0, direct.putCalls)
        assertEquals(1, shizuku.putCalls)
        assertEquals(ExecutionBackend.SHIZUKU, router.lastTrace?.backend)
        assertTrue(router.lastTrace?.fallbackNote?.contains("WRITE_SECURE_SETTINGS未許可") == true)
    }

    @Test
    fun autoMode_combinesBothErrorsWhenDirectAndShizukuBothFail() = runTest {
        val direct = FakeDirectAccessor(
            hasPermission = true,
            failWriteWith = SecurityException("OEM blocked"),
        )
        val shizuku = FakeShizukuGateway(
            failWith = IllegalStateException("Shizuku未起動"),
        )
        val router = HybridSettingsGateway(direct, shizuku) { WriteMethodMode.AUTO }

        val result = router.putValue(SettingsNamespace.SYSTEM, "VIB_FEEDBACK_MAGNITUDE", "0")

        assertTrue(result.isFailure)
        val msg = result.exceptionOrNull()?.message.orEmpty()
        assertTrue(msg.contains("SecurityException"))
        assertTrue(msg.contains("Shizuku未起動"))
    }

    @Test
    fun writeSecureSettingsOnlyMode_doesNotCallShizukuEvenOnError() = runTest {
        val direct = FakeDirectAccessor(hasPermission = false)
        val shizuku = FakeShizukuGateway()
        val router = HybridSettingsGateway(direct, shizuku) { WriteMethodMode.WRITE_SECURE_SETTINGS_ONLY }

        val result = router.putValue(SettingsNamespace.SYSTEM, "VIB_FEEDBACK_MAGNITUDE", "0")

        assertTrue(result.isFailure)
        assertEquals(1, direct.putCalls)
        assertEquals(0, shizuku.putCalls)
    }

    @Test
    fun shizukuOnlyMode_bypassesDirectEvenWhenPermissionGranted() = runTest {
        val direct = FakeDirectAccessor(hasPermission = true)
        val shizuku = FakeShizukuGateway()
        val router = HybridSettingsGateway(direct, shizuku) { WriteMethodMode.SHIZUKU_ONLY }

        val result = router.putValue(SettingsNamespace.SYSTEM, "VIB_FEEDBACK_MAGNITUDE", "0")

        assertTrue(result.isSuccess)
        assertEquals(0, direct.putCalls)
        assertEquals(1, shizuku.putCalls)
        assertEquals(ExecutionBackend.SHIZUKU, router.lastTrace?.backend)
    }
}
