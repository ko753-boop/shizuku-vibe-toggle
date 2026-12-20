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
        exitProcess(0)
    }

    override fun listSettings(namespaceName: String?): String {
        val ns = validateNamespace(namespaceName) ?: return "ERR:不正な領域名です ($namespaceName)"
        return runSettingsCommand(listOf(SETTINGS_BIN, "list", ns))
    }

    override fun getSetting(namespaceName: String?, key: String?): String {
        val ns = validateNamespace(namespaceName) ?: return "ERR:不正な領域名です ($namespaceName)"
        val cleanKey = validateKey(key) ?: return "ERR:不正なキー名です ($key)"
        return runSettingsCommand(listOf(SETTINGS_BIN, "get", ns, cleanKey))
    }

    override fun putSetting(namespaceName: String?, key: String?, value: String?): String {
        val ns = validateNamespace(namespaceName) ?: return "ERR:不正な領域名です ($namespaceName)"
        val cleanKey = validateKey(key) ?: return "ERR:不正なキー名です ($key)"
        if (value == null) return "ERR:書き込む値がnullです"
        return runSettingsCommand(listOf(SETTINGS_BIN, "put", ns, cleanKey, value))
    }

    override fun deleteSetting(namespaceName: String?, key: String?): String {
        val ns = validateNamespace(namespaceName) ?: return "ERR:不正な領域名です ($namespaceName)"
        val cleanKey = validateKey(key) ?: return "ERR:不正なキー名です ($key)"
        return runSettingsCommand(listOf(SETTINGS_BIN, "delete", ns, cleanKey))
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

    private fun runSettingsCommand(command: List<String>): String {
        var process: Process? = null
        return try {
            process = ProcessBuilder(command).start()
            val stdoutBuilder = StringBuilder()
            val stderrBuilder = StringBuilder()

            val outThread = Thread {
                BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8)).use { reader ->
                    val buffer = CharArray(4096)
                    while (true) {
                        val read = reader.read(buffer)
                        if (read == -1) break
                        stdoutBuilder.append(buffer, 0, read)
                    }
                }
            }
            val errThread = Thread {
                BufferedReader(InputStreamReader(process.errorStream, Charsets.UTF_8)).use { reader ->
                    val buffer = CharArray(1024)
                    while (true) {
                        val read = reader.read(buffer)
                        if (read == -1) break
                        stderrBuilder.append(buffer, 0, read)
                    }
                }
            }

            outThread.start()
            errThread.start()

            val finished = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                return "ERR:settings コマンドがタイムアウトしました"
            }

            outThread.join(2000)
            errThread.join(2000)

            val exitCode = process.exitValue()
            if (exitCode == 0) {
                "OK:$stdoutBuilder"
            } else {
                val errText = stderrBuilder.toString().trim().ifEmpty {
                    stdoutBuilder.toString().trim().ifEmpty { "exitCode=$exitCode" }
                }
                "ERR:$errText"
            }
        } catch (t: Throwable) {
            "ERR:${t.javaClass.simpleName}: ${t.message}"
        } finally {
            process?.destroy()
        }
    }

    companion object {
        private const val SETTINGS_BIN = "/system/bin/settings"
        private const val COMMAND_TIMEOUT_SECONDS = 15L
        private val VALID_NAMESPACES = setOf("system", "secure", "global")
    }
}
