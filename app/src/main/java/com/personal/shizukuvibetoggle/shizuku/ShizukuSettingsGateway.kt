package com.personal.shizukuvibetoggle.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.personal.shizukuvibetoggle.BuildConfig
import com.personal.shizukuvibetoggle.ISettingsShellService
import com.personal.shizukuvibetoggle.domain.SettingsDiffEngine
import com.personal.shizukuvibetoggle.domain.SettingsGateway
import com.personal.shizukuvibetoggle.model.SettingsNamespace
import com.personal.shizukuvibetoggle.model.SettingsSnapshot
import com.personal.shizukuvibetoggle.model.ShizukuStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

/**
 * On-demand Shizuku UserService bridge (no 24h resident daemon).
 * Binds SettingsShellService only for the duration of an operation and unbinds immediately after.
 */
class ShizukuSettingsGateway(
    private val context: Context,
) : SettingsGateway {

    private val appContext: Context = context.applicationContext

    fun queryStatus(): ShizukuStatus {
        val installed = isShizukuAppInstalled()
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            return ShizukuStatus(
                isShizukuInstalled = installed,
                isBinderAlive = false,
                isPermissionGranted = false,
            )
        }
        val granted = runCatching {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        val uid = runCatching { Shizuku.getUid() }.getOrNull()
        val version = runCatching { Shizuku.getVersion() }.getOrNull()
        return ShizukuStatus(
            isShizukuInstalled = installed,
            isBinderAlive = true,
            isPermissionGranted = granted,
            uid = uid,
            apiVersion = version,
        )
    }

    fun isShizukuAppInstalled(): Boolean {
        return try {
            appContext.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun requestPermission(requestCode: Int = REQUEST_CODE_SHIZUKU): Boolean {
        return try {
            if (!Shizuku.pingBinder()) return false
            if (Shizuku.isPreV11()) return false
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) return true
            Shizuku.requestPermission(requestCode)
            true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Waits briefly for ShizukuProvider to receive the binder when woken up from cold start
     * (e.g. Quick Settings Tile or AlarmManager BroadcastReceiver).
     */
    suspend fun awaitBinderReady(timeoutMs: Long = 2500L): ShizukuStatus {
        val initial = queryStatus()
        if (initial.isBinderAlive) return initial

        val deferred = CompletableDeferred<Unit>()
        val listener = Shizuku.OnBinderReceivedListener {
            if (!deferred.isCompleted) {
                deferred.complete(Unit)
            }
        }
        try {
            Shizuku.addBinderReceivedListenerSticky(listener)
            withTimeoutOrNull(timeoutMs) { deferred.await() }
        } catch (_: Throwable) {
            // Fall through to status check
        } finally {
            runCatching { Shizuku.removeBinderReceivedListener(listener) }
        }
        return queryStatus()
    }

    override suspend fun listAll(): Result<SettingsSnapshot> = withUserService { service ->
        val systemRaw = unwrapResponse(service.listSettings(SettingsNamespace.SYSTEM.cliName))
        val secureRaw = unwrapResponse(service.listSettings(SettingsNamespace.SECURE.cliName))
        val globalRaw = unwrapResponse(service.listSettings(SettingsNamespace.GLOBAL.cliName))

        SettingsSnapshot(
            capturedAtEpochMs = System.currentTimeMillis(),
            system = SettingsDiffEngine.parseSettingsList(systemRaw),
            secure = SettingsDiffEngine.parseSettingsList(secureRaw),
            global = SettingsDiffEngine.parseSettingsList(globalRaw),
        )
    }

    override suspend fun getValue(
        namespace: SettingsNamespace,
        key: String,
    ): Result<String?> = withUserService { service ->
        val raw = unwrapResponse(service.getSetting(namespace.cliName, key))
        SettingsDiffEngine.parseGetValue(raw)
    }

    override suspend fun putValue(
        namespace: SettingsNamespace,
        key: String,
        value: String,
    ): Result<Unit> = withUserService { service ->
        unwrapResponse(service.putSetting(namespace.cliName, key, value))
        Unit
    }

    override suspend fun deleteValue(
        namespace: SettingsNamespace,
        key: String,
    ): Result<Unit> = withUserService { service ->
        unwrapResponse(service.deleteSetting(namespace.cliName, key))
        Unit
    }

    private suspend fun <T> withUserService(
        block: (ISettingsShellService) -> T,
    ): Result<T> = operationMutex.withLock {
        withContext(Dispatchers.IO) {
            val status = awaitBinderReady()
            if (!status.isBinderAlive) {
                return@withContext Result.failure(
                    IllegalStateException("Shizuku が未起動です。Shizuku を起動してから再試行してください。"),
                )
            }
            if (!status.isPermissionGranted) {
                return@withContext Result.failure(
                    IllegalStateException("Shizuku の権限が未許可です。アプリから権限を許可してください。"),
                )
            }

            val userServiceArgs = Shizuku.UserServiceArgs(
                ComponentName(appContext.packageName, SettingsShellService::class.java.name),
            )
                .daemon(false)
                .tag("settings_shell")
                .processNameSuffix("settings_shell")
                .debuggable(BuildConfig.DEBUG)
                .version(BuildConfig.VERSION_CODE)

            val serviceDeferred = CompletableDeferred<ISettingsShellService>()
            val connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                    val iface = binder?.takeIf { it.pingBinder() }
                        ?.let { ISettingsShellService.Stub.asInterface(it) }
                    if (iface != null && !serviceDeferred.isCompleted) {
                        serviceDeferred.complete(iface)
                    } else if (!serviceDeferred.isCompleted) {
                        serviceDeferred.completeExceptionally(
                            IllegalStateException("Shizuku UserService の Binder が無効です"),
                        )
                    }
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    if (!serviceDeferred.isCompleted) {
                        serviceDeferred.completeExceptionally(
                            IllegalStateException("Shizuku UserService が切断されました"),
                        )
                    }
                }
            }

            var bound = false
            try {
                Shizuku.bindUserService(userServiceArgs, connection)
                bound = true
                val service = withTimeoutOrNull(BIND_TIMEOUT_MS) { serviceDeferred.await() }
                    ?: return@withContext Result.failure(
                        IllegalStateException("Shizuku UserService の接続がタイムアウトしました"),
                    )
                Result.success(block(service))
            } catch (t: Throwable) {
                Result.failure(t)
            } finally {
                if (bound) {
                    runCatching { Shizuku.unbindUserService(userServiceArgs, connection, true) }
                }
            }
        }
    }

    private fun unwrapResponse(raw: String?): String {
        if (raw == null) {
            throw IllegalStateException("Shizuku UserService から応答がありませんでした")
        }
        return when {
            raw.startsWith("OK:") -> raw.removePrefix("OK:")
            raw.startsWith("ERR:") -> throw IllegalStateException(raw.removePrefix("ERR:"))
            else -> throw IllegalStateException("予期しない応答: $raw")
        }
    }

    companion object {
        const val REQUEST_CODE_SHIZUKU = 1001
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        private const val BIND_TIMEOUT_MS = 6000L
        private val operationMutex = Mutex()
    }
}
