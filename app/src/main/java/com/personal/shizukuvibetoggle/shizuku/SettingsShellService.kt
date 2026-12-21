package com.personal.shizukuvibetoggle.shizuku

import android.content.Context
import androidx.annotation.Keep
import com.personal.shizukuvibetoggle.ISettingsShellService
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Privileged Shizuku UserService executed inside Shizuku's shell/root process.
 * Uses ProcessBuilder directly against /system/bin/settings with strict argument validation
 * (no shell string interpolation, no network access, no resident daemon).
 */
@Keep
class SettingsShellService : ISettingsShellService.Stub {

    constructor() : super()

    @Suppress("UNUSED_PARAMETER")
    constructor(context: Context) : super()

    override fun destroy() {
        // Allow the Binder transaction to reply cleanly before terminating the helper process.
        Thread {
            try {
                Thread.sleep(50L)
            } catch (_: InterruptedException) {
            }
            exitProcess(0)
        }.apply {
            isDaemon = true
            start()
        }
    }

    override fun listSettings(namespaceName: String?): String {
        val ns = validateNamespace(namespaceName)
            ?: return "ERR:IllegalArgumentException: 不正な領域名です ($namespaceName)"
        return runSettingsCommand(listOf(SETTINGS_BIN, "list", ns))
    }

    override fun getSetting(namespaceName: String?, key: String?): String {
        val ns = validateNamespace(namespaceName)
            ?: return "ERR:IllegalArgumentException: 不正な領域名です ($namespaceName)"
        val cleanKey = validateKey(key)
            ?: return "ERR:IllegalArgumentException: 不正なキー名です ($key)"
        return runSettingsCommand(listOf(SETTINGS_BIN, "get", ns, cleanKey))
    }

    override fun putSetting(namespaceName: String?, key: String?, value: String?): String {
        val ns = validateNamespace(namespaceName)
            ?: return "ERR:IllegalArgumentException: 不正な領域名です ($namespaceName)"
        val cleanKey = validateKey(key)
            ?: return "ERR:IllegalArgumentException: 不正なキー名です ($key)"
        if (value == null) return "ERR:IllegalArgumentException: 書き込む値がnullです"
        return runSettingsCommand(listOf(SETTINGS_BIN, "put", ns, cleanKey, value))
    }

    override fun deleteSetting(namespaceName: String?, key: String?): String {
        val ns = validateNamespace(namespaceName)
            ?: return "ERR:IllegalArgumentException: 不正な領域名です ($namespaceName)"
        val cleanKey = validateKey(key)
            ?: return "ERR:IllegalArgumentException: 不正なキー名です ($key)"
        return runSettingsCommand(listOf(SETTINGS_BIN, "delete", ns, cleanKey))
    }

    override fun grantPermission(packageName: String?, permission: String?): String {
        val cleanPkg = validatePackageName(packageName)
            ?: return "ERR:IllegalArgumentException: 不正なパッケージ名です ($packageName)"
        val cleanPerm = permission?.trim()
        if (cleanPerm != ALLOWED_GRANT_PERMISSION) {
            return "ERR:SecurityException: 許可対象外の権限です ($permission)"
        }
        return runSettingsCommand(listOf(PM_BIN, "grant", cleanPkg, cleanPerm))
    }

    private fun validateNamespace(namespaceName: String?): String? {
        val trimmed = namespaceName?.trim()?.lowercase() ?: return null
        return if (trimmed in VALID_NAMESPACES) trimmed else null
    }

    private fun validateKey(key: String?): String? {
        val trimmed = key?.trim() ?: return null
        if (trimmed.isEmpty()) return null
        if (trimmed.any { it.isWhitespace() || it == '\u0000' }) return null
        return trimmed
    }

    private fun validatePackageName(packageName: String?): String? {
        val trimmed = packageName?.trim() ?: return null
        return if (PACKAGE_REGEX.matches(trimmed)) trimmed else null
    }

    private fun runSettingsCommand(command: List<String>): String {
        var process: Process? = null
        return try {
            process = ProcessBuilder(command).start()
            val stdoutBuilder = StringBuilder()
            val stderrBuilder = StringBuilder()
            var outError: Throwable? = null
            var errError: Throwable? = null

            val outThread = Thread {
                try {
                    BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8)).use { reader ->
                        val buffer = CharArray(4096)
                        while (true) {
                            val read = reader.read(buffer)
                            if (read == -1) break
                            stdoutBuilder.append(buffer, 0, read)
                        }
                    }
                } catch (t: Throwable) {
                    outError = t
                }
            }
            val errThread = Thread {
                try {
                    BufferedReader(InputStreamReader(process.errorStream, Charsets.UTF_8)).use { reader ->
                        val buffer = CharArray(1024)
                        while (true) {
                            val read = reader.read(buffer)
                            if (read == -1) break
                            stderrBuilder.append(buffer, 0, read)
                        }
                    }
                } catch (t: Throwable) {
                    errError = t
                }
            }

            outThread.start()
            errThread.start()

            val finished = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return "ERR:TimeoutException: settings コマンドがタイムアウトしました (${COMMAND_TIMEOUT_SECONDS}秒, cmd=${command.joinToString(" ")})"
            }

            outThread.join(2000)
            errThread.join(2000)

            val exitCode = process.exitValue()
            val stderrText = stderrBuilder.toString().trim()
            val stdoutText = stdoutBuilder.toString().trim()

            if (exitCode == 0) {
                if (outError != null) {
                    "ERR:${outError!!.javaClass.simpleName}: stdout読取エラー (${outError!!.message})"
                } else {
                    "OK:$stdoutBuilder"
                }
            } else {
                val detailParts = buildList {
                    add("exitCode=$exitCode")
                    if (stderrText.isNotEmpty()) add("stderr=$stderrText")
                    if (stdoutText.isNotEmpty()) add("stdout=$stdoutText")
                    errError?.let { add("errStream=${it.javaClass.simpleName}:${it.message}") }
                    add("cmd=${command.joinToString(" ")}")
                }
                "ERR:${detailParts.joinToString(" | ")}"
            }
        } catch (t: Throwable) {
            "ERR:${t.javaClass.name}: ${t.message ?: "(no message)"} | cmd=${command.joinToString(" ")}"
        } finally {
            if (process?.isAlive == true) {
                process.destroyForcibly()
            }
        }
    }

    companion object {
        private const val SETTINGS_BIN = "/system/bin/settings"
        private const val PM_BIN = "/system/bin/pm"
        private const val ALLOWED_GRANT_PERMISSION = "android.permission.WRITE_SECURE_SETTINGS"
        private const val COMMAND_TIMEOUT_SECONDS = 15L
        private val VALID_NAMESPACES = setOf("system", "secure", "global")
        private val PACKAGE_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")
    }
}
