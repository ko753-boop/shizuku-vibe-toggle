package com.personal.shizukuvibetoggle.domain

import com.personal.shizukuvibetoggle.model.ExecutionBackend
import com.personal.shizukuvibetoggle.model.SettingsNamespace
import com.personal.shizukuvibetoggle.model.SettingsSnapshot
import com.personal.shizukuvibetoggle.model.WriteMethodMode

interface DirectSystemSettingsAccessor {
    fun canWriteSystemSettings(): Boolean
    fun getSystemValue(key: String): Result<String?>
    fun putSystemValue(key: String, value: String): Result<Unit>
    fun deleteSystemValue(key: String): Result<Unit>
}

data class GatewayExecutionTrace(
    val backend: ExecutionBackend,
    val fallbackNote: String? = null,
)

/**
 * Routes settings operations between Android's direct WRITE_SETTINGS API (system namespace)
 * and Shizuku UserService according to [WriteMethodMode], with safe automatic fallback.
 */
class HybridSettingsGateway(
    private val directAccessor: DirectSystemSettingsAccessor,
    private val shizukuGateway: SettingsGateway,
    private val modeProvider: () -> WriteMethodMode,
) : SettingsGateway {

    @Volatile
    var lastTrace: GatewayExecutionTrace? = null
        private set

    override fun lastExecutionSummary(): String? {
        val trace = lastTrace ?: return null
        return if (trace.fallbackNote.isNullOrBlank()) {
            trace.backend.label
        } else {
            "${trace.backend.label} (${trace.fallbackNote})"
        }
    }

    override suspend fun listAll(): Result<SettingsSnapshot> {
        val result = shizukuGateway.listAll()
        if (result.isSuccess) {
            lastTrace = GatewayExecutionTrace(ExecutionBackend.SHIZUKU)
        }
        return result
    }

    override suspend fun getValue(
        namespace: SettingsNamespace,
        key: String,
    ): Result<String?> {
        val mode = modeProvider()
        return when (mode) {
            WriteMethodMode.SHIZUKU_ONLY -> {
                shizukuGateway.getValue(namespace, key).also {
                    if (it.isSuccess) lastTrace = GatewayExecutionTrace(ExecutionBackend.SHIZUKU)
                }
            }

            WriteMethodMode.SYSTEM_ONLY -> {
                if (namespace != SettingsNamespace.SYSTEM) {
                    Result.failure(
                        IllegalStateException("標準権限のみモードは system 領域のみ対応しています (指定=${namespace.cliName})"),
                    )
                } else {
                    directAccessor.getSystemValue(key).also {
                        if (it.isSuccess) lastTrace = GatewayExecutionTrace(ExecutionBackend.DIRECT_SYSTEM)
                    }
                }
            }

            WriteMethodMode.AUTO -> {
                if (namespace == SettingsNamespace.SYSTEM) {
                    val direct = directAccessor.getSystemValue(key)
                    if (direct.isSuccess) {
                        lastTrace = GatewayExecutionTrace(ExecutionBackend.DIRECT_SYSTEM)
                        return direct
                    }
                    val directErr = direct.exceptionOrNull()
                    val fallback = shizukuGateway.getValue(namespace, key)
                    if (fallback.isSuccess) {
                        lastTrace = GatewayExecutionTrace(
                            backend = ExecutionBackend.SHIZUKU,
                            fallbackNote = "標準読取失敗(${formatShortError(directErr)})→Shizuku",
                        )
                        fallback
                    } else {
                        Result.failure(
                            combineErrors("標準読取", directErr, "Shizuku読取", fallback.exceptionOrNull()),
                        )
                    }
                } else {
                    shizukuGateway.getValue(namespace, key).also {
                        if (it.isSuccess) lastTrace = GatewayExecutionTrace(ExecutionBackend.SHIZUKU)
                    }
                }
            }
        }
    }

    override suspend fun putValue(
        namespace: SettingsNamespace,
        key: String,
        value: String,
    ): Result<Unit> {
        val mode = modeProvider()
        return when (mode) {
            WriteMethodMode.SHIZUKU_ONLY -> {
                shizukuGateway.putValue(namespace, key, value).also {
                    if (it.isSuccess) lastTrace = GatewayExecutionTrace(ExecutionBackend.SHIZUKU)
                }
            }

            WriteMethodMode.SYSTEM_ONLY -> {
                if (namespace != SettingsNamespace.SYSTEM) {
                    Result.failure(
                        IllegalStateException("標準権限のみモードは system 領域のみ対応しています (指定=${namespace.cliName})"),
                    )
                } else {
                    directAccessor.putSystemValue(key, value).also {
                        if (it.isSuccess) lastTrace = GatewayExecutionTrace(ExecutionBackend.DIRECT_SYSTEM)
                    }
                }
            }

            WriteMethodMode.AUTO -> {
                if (namespace != SettingsNamespace.SYSTEM) {
                    return shizukuGateway.putValue(namespace, key, value).also {
                        if (it.isSuccess) lastTrace = GatewayExecutionTrace(ExecutionBackend.SHIZUKU)
                    }
                }

                if (!directAccessor.canWriteSystemSettings()) {
                    val fallback = shizukuGateway.putValue(namespace, key, value)
                    return if (fallback.isSuccess) {
                        lastTrace = GatewayExecutionTrace(
                            backend = ExecutionBackend.SHIZUKU,
                            fallbackNote = "WRITE_SETTINGS未許可のためShizuku使用",
                        )
                        fallback
                    } else {
                        val shizukuErr = fallback.exceptionOrNull()
                        Result.failure(
                            IllegalStateException(
                                "WRITE_SETTINGS 未許可、かつ Shizuku 書込失敗: ${formatShortError(shizukuErr)}",
                                shizukuErr,
                            ),
                        )
                    }
                }

                val direct = directAccessor.putSystemValue(key, value)
                if (direct.isSuccess) {
                    lastTrace = GatewayExecutionTrace(ExecutionBackend.DIRECT_SYSTEM)
                    return direct
                }

                val directErr = direct.exceptionOrNull()
                val fallback = shizukuGateway.putValue(namespace, key, value)
                if (fallback.isSuccess) {
                    lastTrace = GatewayExecutionTrace(
                        backend = ExecutionBackend.SHIZUKU,
                        fallbackNote = "標準権限不可(${formatShortError(directErr)})→Shizukuへフォールバック",
                    )
                    fallback
                } else {
                    Result.failure(
                        combineErrors("標準権限書込", directErr, "Shizuku書込", fallback.exceptionOrNull()),
                    )
                }
            }
        }
    }

    override suspend fun deleteValue(
        namespace: SettingsNamespace,
        key: String,
    ): Result<Unit> {
        val mode = modeProvider()
        return when (mode) {
            WriteMethodMode.SHIZUKU_ONLY -> {
                shizukuGateway.deleteValue(namespace, key).also {
                    if (it.isSuccess) lastTrace = GatewayExecutionTrace(ExecutionBackend.SHIZUKU)
                }
            }

            WriteMethodMode.SYSTEM_ONLY -> {
                if (namespace != SettingsNamespace.SYSTEM) {
                    Result.failure(
                        IllegalStateException("標準権限のみモードは system 領域のみ対応しています (指定=${namespace.cliName})"),
                    )
                } else {
                    directAccessor.deleteSystemValue(key).also {
                        if (it.isSuccess) lastTrace = GatewayExecutionTrace(ExecutionBackend.DIRECT_SYSTEM)
                    }
                }
            }

            WriteMethodMode.AUTO -> {
                if (namespace == SettingsNamespace.SYSTEM && directAccessor.canWriteSystemSettings()) {
                    val direct = directAccessor.deleteSystemValue(key)
                    if (direct.isSuccess) {
                        lastTrace = GatewayExecutionTrace(ExecutionBackend.DIRECT_SYSTEM)
                        return direct
                    }
                    val directErr = direct.exceptionOrNull()
                    val fallback = shizukuGateway.deleteValue(namespace, key)
                    if (fallback.isSuccess) {
                        lastTrace = GatewayExecutionTrace(
                            backend = ExecutionBackend.SHIZUKU,
                            fallbackNote = "標準権限削除不可(${formatShortError(directErr)})→Shizukuへフォールバック",
                        )
                        return fallback
                    }
                    return Result.failure(
                        combineErrors("標準権限削除", directErr, "Shizuku削除", fallback.exceptionOrNull()),
                    )
                }
                shizukuGateway.deleteValue(namespace, key).also {
                    if (it.isSuccess) lastTrace = GatewayExecutionTrace(ExecutionBackend.SHIZUKU)
                }
            }
        }
    }

    private fun formatShortError(t: Throwable?): String {
        if (t == null) return "不明なエラー"
        return "${t.javaClass.simpleName}: ${t.message ?: "(no message)"}"
    }

    private fun combineErrors(
        firstLabel: String,
        firstErr: Throwable?,
        secondLabel: String,
        secondErr: Throwable?,
    ): IllegalStateException {
        val msg = "$firstLabel 失敗 (${formatShortError(firstErr)}) / $secondLabel 失敗 (${formatShortError(secondErr)})"
        return IllegalStateException(msg, secondErr ?: firstErr)
    }
}
