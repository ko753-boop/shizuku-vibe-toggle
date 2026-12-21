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
        var canWrite: Boolean = true,
        var failWriteWith: Throwable? = null,
    ) : DirectSystemSettingsAccessor {
        val store = mutableMapOf<String, String>()
        var putCalls = 0

        override fun canWriteSystemSettings(): Boolean = canWrite

        override fun getSystemValue(key: String): Result<String?> = Result.success(store[key])

        override fun putSystemValue(key: String, value: String): Result<Unit> {
            putCalls++
            failWriteWith?.let { return Result.failure(it) }
            if (!canWrite) return Result.failure(SecurityException("WRITE_SETTINGS not granted"))
            store[key] = value
            return Result.success(Unit)
        }

        override fun deleteSystemValue(key: String): Result<Unit> {
            failWriteWith?.let { return Result.failure(it) }
            if (!canWrite) return Result.failure(SecurityException("WRITE_SETTINGS not granted"))
            store.remove(key)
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
    fun autoMode_prefersDirectWriteSettingsForSystemKeyWithoutCallingShizuku() = runTest {
        val direct = FakeDirectAccessor(canWrite = true).apply {
            store["VIB_FEEDBACK_MAGNITUDE"] = "2"
        }
        val shizuku = FakeShizukuGateway(failWith = IllegalStateException("Shizuku stopped"))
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
        assertEquals("0", direct.store["VIB_FEEDBACK_MAGNITUDE"])
        assertEquals(1, direct.putCalls)
        assertEquals(0, shizuku.putCalls)
        assertEquals(ExecutionBackend.DIRECT_SYSTEM, router.lastTrace?.backend)
    }

    @Test
    fun autoMode_fallsBackToShizukuWhenDirectThrowsSecurityException() = runTest {
        val direct = FakeDirectAccessor(
            canWrite = true,
            failWriteWith = SecurityException("OEM blocked Settings.System.putInt"),
        ).apply {
            store["VIB_FEEDBACK_MAGNITUDE"] = "2"
        }
        val shizuku = FakeShizukuGateway()
        val router = HybridSettingsGateway(direct, shizuku) { WriteMethodMode.AUTO }

        val result = router.putValue(SettingsNamespace.SYSTEM, "VIB_FEEDBACK_MAGNITUDE", "0")

        assertTrue(result.isSuccess)
        assertEquals(1, direct.putCalls)
        assertEquals(1, shizuku.putCalls)
        assertEquals("0", shizuku.store[SettingsNamespace.SYSTEM to "VIB_FEEDBACK_MAGNITUDE"])
        assertEquals(ExecutionBackend.SHIZUKU, router.lastTrace?.backend)
        assertTrue(router.lastTrace?.fallbackNote?.contains("SecurityException") == true)
    }

    @Test
    fun autoMode_combinesBothErrorsWhenDirectAndShizukuBothFail() = runTest {
        val direct = FakeDirectAccessor(
            canWrite = true,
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
    fun systemOnlyMode_rejectsNonSystemNamespaceAndDoesNotCallShizuku() = runTest {
        val direct = FakeDirectAccessor(canWrite = true)
        val shizuku = FakeShizukuGateway()
        val router = HybridSettingsGateway(direct, shizuku) { WriteMethodMode.SYSTEM_ONLY }

        val result = router.putValue(SettingsNamespace.SECURE, "some_secure_key", "1")

        assertTrue(result.isFailure)
        assertEquals(0, direct.putCalls)
        assertEquals(0, shizuku.putCalls)
    }

    @Test
    fun shizukuOnlyMode_bypassesDirectEvenWhenWriteSettingsIsGranted() = runTest {
        val direct = FakeDirectAccessor(canWrite = true)
        val shizuku = FakeShizukuGateway()
        val router = HybridSettingsGateway(direct, shizuku) { WriteMethodMode.SHIZUKU_ONLY }

        val result = router.putValue(SettingsNamespace.SYSTEM, "VIB_FEEDBACK_MAGNITUDE", "0")

        assertTrue(result.isSuccess)
        assertEquals(0, direct.putCalls)
        assertEquals(1, shizuku.putCalls)
        assertEquals(ExecutionBackend.SHIZUKU, router.lastTrace?.backend)
    }
}
