package com.personal.shizukuvibetoggle.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.DeadObjectException
import android.os.IBinder
import android.os.RemoteException
import com.personal.shizukuvibetoggle.BuildConfig
import com.personal.shizukuvibetoggle.ISettingsShellService
import com.personal.shizukuvibetoggle.domain.SettingsDiffEngine
import com.personal.shizukuvibetoggle.domain.SettingsGateway
import com.personal.shizukuvibetoggle.model.SettingsNamespace
import com.personal.shizukuvibetoggle.model.SettingsSnapshot
import com.personal.shizukuvibetoggle.model.ShizukuStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

/**
 * Stabilized Shizuku UserService bridge (daemon=false, non-resident).
 *
 * Keeps the bound UserService alive briefly during active UI interaction (idle auto-unbind)
 * so consecutive commands (e.g. getValue -> putValue during toggle) reuse the same live Binder
 * instead of triggering unbind(remove=true) -> exitProcess(0) races and spurious onServiceDisconnected errors.
 * Automatically rebinds and retries once if the Binder died or disconnected.
 */
class ShizukuSettingsGateway(
    context: Context,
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

    /**
     * Releases the cached UserService connection safely (e.g. on Activity onStop or after Tile/Alarm completes).
     */
    fun releaseConnectionAsync() {
        poolScope.launch {
            releaseConnection()
        }
    }

    suspend fun releaseConnection() {
        connectionMutex.withLock {
            idleUnbindJob?.cancel()
            idleUnbindJob = null
            unbindActiveLocked(remove = true)
        }
    }

    override suspend fun listAll(): Result<SettingsSnapshot> = executeWithRetry("listAll") { service ->
        val systemRaw = unwrapResponse(service.listSettings(SettingsNamespace.SYSTEM.cliName), "settings list system")
        val secureRaw = unwrapResponse(service.listSettings(SettingsNamespace.SECURE.cliName), "settings list secure")
        val globalRaw = unwrapResponse(service.listSettings(SettingsNamespace.GLOBAL.cliName), "settings list global")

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
    ): Result<String?> = executeWithRetry("get ${namespace.cliName}/$key") { service ->
        val raw = unwrapResponse(
            service.getSetting(namespace.cliName, key),
            "settings get ${namespace.cliName} $key",
        )
        SettingsDiffEngine.parseGetValue(raw)
    }

    override suspend fun putValue(
        namespace: SettingsNamespace,
        key: String,
        value: String,
    ): Result<Unit> = executeWithRetry("put ${namespace.cliName}/$key=$value") { service ->
        unwrapResponse(
            service.putSetting(namespace.cliName, key, value),
            "settings put ${namespace.cliName} $key $value",
        )
        Unit
    }

    override suspend fun deleteValue(
        namespace: SettingsNamespace,
        key: String,
    ): Result<Unit> = executeWithRetry("delete ${namespace.cliName}/$key") { service ->
        unwrapResponse(
            service.deleteSetting(namespace.cliName, key),
            "settings delete ${namespace.cliName} $key",
        )
        Unit
    }

    suspend fun grantWriteSecureSettings(): Result<String> =
        executeWithRetry("pm grant WRITE_SECURE_SETTINGS") { service ->
            unwrapResponse(
                service.grantPermission(
                    appContext.packageName,
                    android.Manifest.permission.WRITE_SECURE_SETTINGS,
                ),
                "pm grant ${appContext.packageName} android.permission.WRITE_SECURE_SETTINGS",
            ).trim()
        }

    private suspend fun <T> executeWithRetry(
        operationLabel: String,
        block: (ISettingsShellService) -> T,
    ): Result<T> = connectionMutex.withLock {
        withContext(Dispatchers.IO) {
            idleUnbindJob?.cancel()
            idleUnbindJob = null

            val status = awaitBinderReady()
            if (!status.isBinderAlive) {
                unbindActiveLocked(remove = false)
                return@withContext Result.failure(
                    IllegalStateException("Shizuku が未起動です。Shizuku を起動してから再試行してください。"),
                )
            }
            if (!status.isPermissionGranted) {
                return@withContext Result.failure(
                    IllegalStateException("Shizuku の権限が未許可です。アプリから権限を許可してください。"),
                )
            }

            var lastError: Throwable? = null
            for (attempt in 1..MAX_ATTEMPTS) {
                val service = try {
                    getOrBindServiceLocked()
                } catch (t: Throwable) {
                    lastError = t
                    unbindActiveLocked(remove = true)
                    if (attempt < MAX_ATTEMPTS) {
                        delay(RETRY_DELAY_MS)
                        continue
                    }
                    break
                }

                try {
                    val result = block(service)
                    scheduleIdleUnbindLocked()
                    return@withContext Result.success(result)
                } catch (t: Throwable) {
                    val isBinderDisconnect = isRetryableBinderFailure(t)
                    lastError = t
                    if (isBinderDisconnect && attempt < MAX_ATTEMPTS) {
                        // Service disconnected or died mid-call: tear down and rebind automatically
                        unbindActiveLocked(remove = true)
                        delay(RETRY_DELAY_MS)
                        continue
                    }
                    if (isBinderDisconnect) {
                        unbindActiveLocked(remove = true)
                    } else {
                        scheduleIdleUnbindLocked()
                    }
                    break
                }
            }

            val err = lastError ?: IllegalStateException("不明な Shizuku エラー")
            val detail = "${err.javaClass.simpleName}: ${err.message ?: "(no message)"} [$operationLabel]"
            Result.failure(IllegalStateException(detail, err))
        }
    }

    private suspend fun getOrBindServiceLocked(): ISettingsShellService {
        val current = activeService
        if (current != null && isServiceBinderAlive(current)) {
            return current
        }

        // Clean up any dead/stale connection before binding fresh
        if (activeConnection != null || activeService != null) {
            unbindActiveLocked(remove = true)
        }

        // Wait briefly if a previous unbind(remove=true) just ran, so Shizuku finishes process teardown
        val elapsedSinceUnbind = System.currentTimeMillis() - lastUnbindEpochMs
        if (elapsedSinceUnbind in 0 until REBIND_COOLDOWN_MS) {
            delay(REBIND_COOLDOWN_MS - elapsedSinceUnbind)
        }

        val args = Shizuku.UserServiceArgs(
            ComponentName(appContext.packageName, SettingsShellService::class.java.name),
        )
            .daemon(false)
            .tag(USER_SERVICE_TAG)
            .processNameSuffix(USER_SERVICE_TAG)
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)

        val serviceDeferred = CompletableDeferred<ISettingsShellService>()
        lateinit var connection: ServiceConnection
        connection = object : ServiceConnection {
            @Volatile
            private var connectedOnce = false

            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                val iface = binder?.takeIf { it.isBinderAlive && it.pingBinder() }
                    ?.let { ISettingsShellService.Stub.asInterface(it) }
                if (iface != null) {
                    connectedOnce = true
                    activeService = iface
                    activeConnection = this
                    activeArgs = args
                    if (!serviceDeferred.isCompleted) {
                        serviceDeferred.complete(iface)
                    }
                } else if (!serviceDeferred.isCompleted) {
                    serviceDeferred.completeExceptionally(
                        IllegalStateException("Shizuku UserService の Binder が無効です (pingBinder=false)"),
                    )
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                // Ignore stale disconnect callbacks before this connection ever connected,
                // so teardown of a prior process does not abort a fresh bindUserService() attempt.
                if (activeConnection === this) {
                    activeService = null
                }
                if (connectedOnce && !serviceDeferred.isCompleted) {
                    serviceDeferred.completeExceptionally(
                        DeadObjectException("Shizuku UserService が接続直後に切断されました"),
                    )
                }
            }
        }

        try {
            Shizuku.bindUserService(args, connection)
        } catch (t: Throwable) {
            throw IllegalStateException("Shizuku.bindUserService 失敗: ${t.javaClass.simpleName}: ${t.message}", t)
        }

        val boundService = withTimeoutOrNull(BIND_TIMEOUT_MS) { serviceDeferred.await() }
        if (boundService == null) {
            runCatching { Shizuku.unbindUserService(args, connection, true) }
            lastUnbindEpochMs = System.currentTimeMillis()
            throw IllegalStateException("Shizuku UserService の接続がタイムアウトしました (${BIND_TIMEOUT_MS}ms)")
        }

        return boundService
    }

    private fun unbindActiveLocked(remove: Boolean) {
        val conn = activeConnection
        val args = activeArgs
        activeService = null
        activeConnection = null
        activeArgs = null
        if (conn != null && args != null) {
            runCatching { Shizuku.unbindUserService(args, conn, remove) }
            if (remove) {
                lastUnbindEpochMs = System.currentTimeMillis()
            }
        }
    }

    private fun scheduleIdleUnbindLocked() {
        idleUnbindJob?.cancel()
        idleUnbindJob = poolScope.launch {
            delay(IDLE_UNBIND_DELAY_MS)
            connectionMutex.withLock {
                unbindActiveLocked(remove = true)
            }
        }
    }

    private fun isServiceBinderAlive(service: ISettingsShellService): Boolean {
        return runCatching {
            val binder = service.asBinder()
            binder.isBinderAlive && binder.pingBinder()
        }.getOrDefault(false)
    }

    private fun isRetryableBinderFailure(t: Throwable): Boolean {
        return t is DeadObjectException ||
            t is RemoteException ||
            t.cause is DeadObjectException ||
            t.cause is RemoteException ||
            (t.message?.contains("切断", ignoreCase = true) == true) ||
            (t.message?.contains("タイムアウト", ignoreCase = true) == true)
    }

    private fun unwrapResponse(raw: String?, cmdDesc: String): String {
        if (raw == null) {
            throw DeadObjectException("Shizuku UserService から応答がありませんでした ($cmdDesc)")
        }
        return when {
            raw.startsWith("OK:") -> raw.removePrefix("OK:")
            raw.startsWith("ERR:") -> throw IllegalStateException("Shizuku実行エラー [$cmdDesc]: ${raw.removePrefix("ERR:")}")
            else -> throw IllegalStateException("Shizuku予期しない応答 [$cmdDesc]: $raw")
        }
    }

    companion object {
        const val REQUEST_CODE_SHIZUKU = 1001
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

        private const val USER_SERVICE_TAG = "settings_shell"
        private const val BIND_TIMEOUT_MS = 6000L
        private const val REBIND_COOLDOWN_MS = 350L
        private const val RETRY_DELAY_MS = 350L
        private const val IDLE_UNBIND_DELAY_MS = 30_000L
        private const val MAX_ATTEMPTS = 2

        private val connectionMutex = Mutex()
        private val poolScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        @Volatile
        private var activeService: ISettingsShellService? = null

        @Volatile
        private var activeConnection: ServiceConnection? = null

        @Volatile
        private var activeArgs: Shizuku.UserServiceArgs? = null

        @Volatile
        private var lastUnbindEpochMs: Long = 0L

        private var idleUnbindJob: Job? = null
    }
}
