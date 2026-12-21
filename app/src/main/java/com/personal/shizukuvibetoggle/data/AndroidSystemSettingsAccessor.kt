package com.personal.shizukuvibetoggle.data

import android.content.Context
import android.provider.Settings
import com.personal.shizukuvibetoggle.domain.DirectSystemSettingsAccessor

/**
 * Reads and writes Android `system` namespace settings directly via ContentResolver / Settings.System
 * using the standard WRITE_SETTINGS ("Modify system settings") permission.
 */
class AndroidSystemSettingsAccessor(
    context: Context,
) : DirectSystemSettingsAccessor {

    private val appContext = context.applicationContext

    override fun canWriteSystemSettings(): Boolean {
        return runCatching { Settings.System.canWrite(appContext) }.getOrDefault(false)
    }

    override fun getSystemValue(key: String): Result<String?> {
        return try {
            val value = Settings.System.getString(appContext.contentResolver, key)
            Result.success(value)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override fun putSystemValue(key: String, value: String): Result<Unit> {
        if (!canWriteSystemSettings()) {
            return Result.failure(
                SecurityException("システム設定の変更 (WRITE_SETTINGS) 権限が未許可です"),
            )
        }
        return try {
            val resolver = appContext.contentResolver
            val intValue = value.toIntOrNull()
            val wrote = if (intValue != null) {
                Settings.System.putInt(resolver, key, intValue)
            } else {
                Settings.System.putString(resolver, key, value)
            }
            if (!wrote) {
                val methodName = if (intValue != null) "putInt" else "putString"
                return Result.failure(
                    IllegalStateException("Settings.System.$methodName が false を返しました (key=$key, value=$value)"),
                )
            }

            // Read back to verify the OEM/system actually accepted the new value
            val readBack = Settings.System.getString(resolver, key)
            val verified = if (intValue != null) {
                readBack == value || readBack?.toIntOrNull() == intValue
            } else {
                readBack == value
            }
            if (!verified) {
                return Result.failure(
                    IllegalStateException("Settings.System 書込後の値が一致しません (期待=$value, 実測=$readBack)"),
                )
            }

            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override fun deleteSystemValue(key: String): Result<Unit> {
        if (!canWriteSystemSettings()) {
            return Result.failure(
                SecurityException("システム設定の変更 (WRITE_SETTINGS) 権限が未許可です"),
            )
        }
        return try {
            val wrote = Settings.System.putString(appContext.contentResolver, key, null)
            if (!wrote) {
                Result.failure(
                    IllegalStateException("Settings.System.putString(null) が false を返しました (key=$key)"),
                )
            } else {
                Result.success(Unit)
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
