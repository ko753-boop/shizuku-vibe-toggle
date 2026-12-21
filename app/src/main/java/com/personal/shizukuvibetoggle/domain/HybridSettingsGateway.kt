package com.personal.shizukuvibetoggle.domain

import com.personal.shizukuvibetoggle.model.ExecutionBackend
import com.personal.shizukuvibetoggle.model.SettingsNamespace
import com.personal.shizukuvibetoggle.model.SettingsSnapshot
import com.personal.shizukuvibetoggle.model.WriteMethodMode

interface DirectSettingsAccessor {
    fun hasWriteSecureSettings(): Boolean
    fun getValue(namespace: SettingsNamespace, key: String): Result<String?>
    fun putValue(namespace: SettingsNamespace, key: String, value: String): Result<Unit>
    fun deleteValue(namespace: SettingsNamespace, key: String): Result<Unit>
}

data class GatewayExecutionTrace(
    val backend: ExecutionBackend,
    val fallbackNote: String? = null,
)

/**
 * Routes settings operations between Android direct APIs (WRITE_SECURE_SETTINGS)
 * and Shizuku UserService according to [WriteMethodMode], with safe automatic fallback.
 */
class HybridSettingsGateway(
    private val directAccessor: DirectSettingsAccessor,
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
        return when (modeProvider()) {
            WriteMethodMode.SHIZUKU_ONLY -> {
                shizukuGateway.getValue(namespace, key).also {
                    if (it.isSuccess) lastTrace = GatewayExecutionTrace(ExecutionBackend.SHIZUKU)
                }
            }

            WriteMethodMode.WRITE_SECURE_SETTINGS_ONLY -> {
                directAccessor.getValue(namespace, key).also {
                    if (it.isSuccess) lastTrace = GatewayExecutionTrace(ExecutionBackend.WRITE_SECURE_SETTINGS)
                }
            }

            WriteMethodMode.AUTO -> {
                val direct = directAccessor.getValue(namespace, key)
                if (direct.isSuccess) {
                    lastTrace = GatewayExecutionTrace(ExecutionBackend.WRITE_SECURE_SETTINGS)
                    return direct
                }
                val directErr = direct.exceptionOrNull()
                val fallback = shizukuGateway.getValue(namespace, key)
                if (fallback.isSuccess) {
                    lastTrace = GatewayExecutionTrace(
                        backend = ExecutionBackend.SHIZUKU,
                        fallbackNote = "直接読取失敗(${formatShortError(directErr)})→Shizuku",
                    )
                    fallback
                } else {
                    Result.failure(
                        combineErrors("直接読取", directErr, "Shizuku読取", fallback.exceptionOrNull()),
                    )
                }
            }
        }
    }

    override suspend fun putValue(
        namespace: SettingsNamespace,
        key: String,
        value: String,
    ): Result<Unit> {
        return when (modeProvider()) {
            WriteMethodMode.SHIZUKU_ONLY -> {
                shizukuGateway.putValue(namespace, key, value).also {
                    if (it.isSuccess) lastTrace = GatewayExecutionTrace(ExecutionBackend.SHIZUKU)
                }
            }

            WriteMethodMode.WRITE_SECURE_SETTINGS_ONLY -> {
                directAccessor.putValue(namespace, key, value).also {
                    if (it.isSuccess) lastTrace = GatewayExecutionTrace(ExecutionBackend.WRITE_SECURE_SETTINGS)
                }
            }

            WriteMethodMode.AUTO -> {
                if (!directAccessor.hasWriteSecureSettings()) {
                    val fallback = shizukuGateway.putValue(namespace, key, value)
                    return if (fallback.isSuccess) {
                        lastTrace = GatewayExecutionTrace(
                            backend = ExecutionBackend.SHIZUKU,
                            fallbackNote = "WRITE_SECURE_SETTINGS未許可のためShizuku使用",
                        )
                        fallback
                    } else {
                        val shizukuErr = fallback.exceptionOrNull()
                        Result.failure(
                            IllegalStateException(
                                "WRITE_SECURE_SETTINGS 未許可、かつ Shizuku 書込失敗: ${formatShortError(shizukuErr)}",
                                shizukuErr,
                            ),
                        )
                    }
                }

                val direct = directAccessor.putValue(namespace, key, value)
                if (direct.isSuccess) {
                    lastTrace = GatewayExecutionTrace(ExecutionBackend.WRITE_SECURE_SETTINGS)
                    return direct
                }

                val directErr = direct.exceptionOrNull()
                val fallback = shizukuGateway.putValue(namespace, key, value)
                if (fallback.isSuccess) {
                    lastTrace = GatewayExecutionTrace(
                        backend = ExecutionBackend.SHIZUKU,
                        fallbackNote = "直接書込失敗(${formatShortError(directErr)})→Shizukuへフォールバック",
                    )
                    fallback
                } else {
                    Result.failure(
                        combineErrors("直接書込", directErr, "Shizuku書込", fallback.exceptionOrNull()),
                    )
                }
            }
        }
    }

    override suspend fun deleteValue(
        namespace: SettingsNamespace,
        key: String,
    ): Result<Unit> {
        return when (modeProvider()) {
            WriteMethodMode.SHIZUKU_ONLY -> {
                shizukuGateway.deleteValue(namespace, key).also {
                    if (it.isSuccess) lastTrace = GatewayExecutionTrace(ExecutionBackend.SHIZUKU)
                }
            }

            WriteMethodMode.WRITE_SECURE_SETTINGS_ONLY -> {
                directAccessor.deleteValue(namespace, key).also {
                    if (it.isSuccess) lastTrace = GatewayExecutionTrace(ExecutionBackend.WRITE_SECURE_SETTINGS)
                }
            }

            WriteMethodMode.AUTO -> {
                if (directAccessor.hasWriteSecureSettings()) {
                    val direct = directAccessor.deleteValue(namespace, key)
                    if (direct.isSuccess) {
                        lastTrace = GatewayExecutionTrace(ExecutionBackend.WRITE_SECURE_SETTINGS)
                        return direct
                    }
                    val directErr = direct.exceptionOrNull()
                    val fallback = shizukuGateway.deleteValue(namespace, key)
                    if (fallback.isSuccess) {
                        lastTrace = GatewayExecutionTrace(
                            backend = ExecutionBackend.SHIZUKU,
                            fallbackNote = "直接削除失敗(${formatShortError(directErr)})→Shizukuへフォールバック",
                        )
                        return fallback
                    }
                    return Result.failure(
                        combineErrors("直接削除", directErr, "Shizuku削除", fallback.exceptionOrNull()),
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
