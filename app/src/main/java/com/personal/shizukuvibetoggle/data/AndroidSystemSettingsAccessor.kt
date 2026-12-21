package com.personal.shizukuvibetoggle.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import com.personal.shizukuvibetoggle.domain.DirectSettingsAccessor
import com.personal.shizukuvibetoggle.model.SettingsNamespace

/**
 * Directly reads and writes Android settings via ContentResolver / Settings.{System,Secure,Global}
 * using WRITE_SECURE_SETTINGS (granted once via Shizuku or ADB `pm grant`).
 */
class AndroidSystemSettingsAccessor(
    context: Context,
) : DirectSettingsAccessor {

    private val appContext = context.applicationContext

    override fun hasWriteSecureSettings(): Boolean {
        return runCatching {
            appContext.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
                PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    override fun getValue(namespace: SettingsNamespace, key: String): Result<String?> {
        return try {
            val resolver = appContext.contentResolver
            val value = when (namespace) {
                SettingsNamespace.SYSTEM -> Settings.System.getString(resolver, key)
                SettingsNamespace.SECURE -> Settings.Secure.getString(resolver, key)
                SettingsNamespace.GLOBAL -> Settings.Global.getString(resolver, key)
            }
            Result.success(value)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override fun putValue(namespace: SettingsNamespace, key: String, value: String): Result<Unit> {
        if (!hasWriteSecureSettings()) {
            return Result.failure(
                SecurityException("WRITE_SECURE_SETTINGS 権限が未許可です"),
            )
        }
        return try {
            val resolver = appContext.contentResolver
            val intValue = value.toIntOrNull()
            val wrote = when (namespace) {
                SettingsNamespace.SYSTEM -> if (intValue != null) {
                    Settings.System.putInt(resolver, key, intValue)
                } else {
                    Settings.System.putString(resolver, key, value)
                }
                SettingsNamespace.SECURE -> if (intValue != null) {
                    Settings.Secure.putInt(resolver, key, intValue)
                } else {
                    Settings.Secure.putString(resolver, key, value)
                }
                SettingsNamespace.GLOBAL -> if (intValue != null) {
                    Settings.Global.putInt(resolver, key, intValue)
                } else {
                    Settings.Global.putString(resolver, key, value)
                }
            }
            if (!wrote) {
                val methodName = if (intValue != null) "putInt" else "putString"
                return Result.failure(
                    IllegalStateException("Settings.${namespace.cliName}.$methodName が false を返しました (key=$key, value=$value)"),
                )
            }

            // Read back to verify the system actually accepted and persisted the new value
            val readBack = getValue(namespace, key).getOrNull()
            val verified = if (intValue != null) {
                readBack == value || readBack?.toIntOrNull() == intValue
            } else {
                readBack == value
            }
            if (!verified) {
                return Result.failure(
                    IllegalStateException("直接書込後の検証不一致 (期待=$value, 実測=$readBack)"),
                )
            }

            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override fun deleteValue(namespace: SettingsNamespace, key: String): Result<Unit> {
        if (!hasWriteSecureSettings()) {
            return Result.failure(
                SecurityException("WRITE_SECURE_SETTINGS 権限が未許可です"),
            )
        }
        return try {
            val resolver = appContext.contentResolver
            val wrote = when (namespace) {
                SettingsNamespace.SYSTEM -> Settings.System.putString(resolver, key, null)
                SettingsNamespace.SECURE -> Settings.Secure.putString(resolver, key, null)
                SettingsNamespace.GLOBAL -> Settings.Global.putString(resolver, key, null)
            }
            if (!wrote) {
                Result.failure(
                    IllegalStateException("Settings.${namespace.cliName}.putString(null) が false を返しました (key=$key)"),
                )
            } else {
                Result.success(Unit)
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
