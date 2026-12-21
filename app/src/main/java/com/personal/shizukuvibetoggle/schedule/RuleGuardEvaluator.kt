package com.personal.shizukuvibetoggle.schedule

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.personal.shizukuvibetoggle.model.ChargingCondition
import com.personal.shizukuvibetoggle.model.RuleGuardConfig
import com.personal.shizukuvibetoggle.model.ScreenCondition
import com.personal.shizukuvibetoggle.model.WifiCondition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.sqrt

data class WifiSsidProbe(
    val wifiConnected: Boolean,
    val ssid: String?,
    val locationPermissionGranted: Boolean,
)

data class DeviceGuardSnapshot(
    val isCharging: Boolean,
    val chargingDetail: String = if (isCharging) "充電中" else "非充電",
    val wifiConnected: Boolean,
    val wifiSsid: String? = null,
    val locationPermissionGranted: Boolean = false,
    val isScreenInteractive: Boolean,
    val isDeviceStill: Boolean? = null,
    val stillnessDetail: String? = null,
)

data class GuardEvaluationResult(
    val passed: Boolean,
    val failedReasons: List<String>,
) {
    fun failureSummary(): String = failedReasons.joinToString(" / ")
}

/**
 * Evaluates execution guard conditions (charging, Wi-Fi, optional SSID, screen-off,
 * optional short single-shot stillness sensor) right before running an automation rule.
 */
object RuleGuardEvaluator {

    private const val STILLNESS_SAMPLE_DURATION_MS = 1800L
    private const val STILLNESS_MAX_DELTA_THRESHOLD = 0.85f

    /**
     * Pure evaluation function (unit-testable without Android framework).
     */
    fun evaluateSnapshot(
        guard: RuleGuardConfig,
        state: DeviceGuardSnapshot,
    ): GuardEvaluationResult {
        val failed = mutableListOf<String>()

        when (guard.chargingCondition) {
            ChargingCondition.ANY -> Unit
            ChargingCondition.CHARGING_ONLY -> {
                if (!state.isCharging) {
                    failed += "充電中のみ (現在: ${state.chargingDetail})"
                }
            }
            ChargingCondition.NOT_CHARGING_ONLY -> {
                if (state.isCharging) {
                    failed += "非充電時のみ (現在: ${state.chargingDetail})"
                }
            }
        }

        when (guard.wifiCondition) {
            WifiCondition.ANY -> Unit
            WifiCondition.CONNECTED_ONLY -> {
                if (!state.wifiConnected) {
                    failed += "Wi-Fi接続中のみ (現在: 未接続)"
                }
            }
            WifiCondition.DISCONNECTED_ONLY -> {
                if (state.wifiConnected) {
                    failed += "Wi-Fi非接続時のみ (現在: 接続中)"
                }
            }
        }

        val targetSsid = guard.requiredSsid.trim()
        if (targetSsid.isNotEmpty()) {
            when {
                !state.wifiConnected -> {
                    failed += "指定SSID($targetSsid)不一致 (Wi-Fi未接続)"
                }
                !state.locationPermissionGranted -> {
                    failed += "指定SSID($targetSsid)判定不可 (位置情報権限が未許可)"
                }
                state.wifiSsid == null -> {
                    failed += "指定SSID($targetSsid)取得不可 (位置情報サービスONを確認)"
                }
                !state.wifiSsid.equals(targetSsid, ignoreCase = true) -> {
                    failed += "指定SSID不一致 (現在: ${state.wifiSsid} / 条件: $targetSsid)"
                }
            }
        }

        when (guard.screenCondition) {
            ScreenCondition.ANY -> Unit
            ScreenCondition.SCREEN_OFF_ONLY -> {
                if (state.isScreenInteractive) {
                    failed += "画面消灯中のみ (現在: 画面点灯中)"
                }
            }
        }

        if (guard.requireDeviceStill) {
            if (state.isDeviceStill == false) {
                val detail = state.stillnessDetail ?: "移動・振動を検知"
                failed += "静止判定未達 ($detail)"
            }
        }

        return GuardEvaluationResult(
            passed = failed.isEmpty(),
            failedReasons = failed,
        )
    }

    suspend fun evaluateOnDevice(
        context: Context,
        guard: RuleGuardConfig,
    ): GuardEvaluationResult = withContext(Dispatchers.Default) {
        if (!guard.hasAnyCondition()) {
            return@withContext GuardEvaluationResult(passed = true, failedReasons = emptyList())
        }
        val snapshot = probeDeviceState(context, guard)
        evaluateSnapshot(guard, snapshot)
    }

    suspend fun probeDeviceState(
        context: Context,
        guard: RuleGuardConfig,
    ): DeviceGuardSnapshot {
        val (isCharging, chargingDetail) = probeCharging(context)
        val wifiProbe = probeWifiSsid(context)
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isInteractive = pm?.isInteractive ?: false

        val (still, stillDetail) = if (guard.requireDeviceStill) {
            probeStillnessSingleShot(context)
        } else {
            null to null
        }

        return DeviceGuardSnapshot(
            isCharging = isCharging,
            chargingDetail = chargingDetail,
            wifiConnected = wifiProbe.wifiConnected,
            wifiSsid = wifiProbe.ssid,
            locationPermissionGranted = wifiProbe.locationPermissionGranted,
            isScreenInteractive = isInteractive,
            isDeviceStill = still,
            stillnessDetail = stillDetail,
        )
    }

    fun isLocationPermissionGranted(context: Context): Boolean {
        return context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun probeWifiSsid(context: Context): WifiSsidProbe {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNetwork = cm?.activeNetwork
        val capabilities = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val wifiConnected = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val hasLocation = isLocationPermissionGranted(context)
        if (!wifiConnected) {
            return WifiSsidProbe(
                wifiConnected = false,
                ssid = null,
                locationPermissionGranted = hasLocation,
            )
        }
        if (!hasLocation) {
            return WifiSsidProbe(
                wifiConnected = true,
                ssid = null,
                locationPermissionGranted = false,
            )
        }

        var rawSsid: String? = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val info = capabilities?.transportInfo as? WifiInfo
            rawSsid = info?.ssid
        }
        if (rawSsid.isNullOrBlank() || rawSsid == "<unknown ssid>") {
            @Suppress("DEPRECATION")
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            @Suppress("DEPRECATION")
            rawSsid = wm?.connectionInfo?.ssid
        }
        val cleanSsid = rawSsid
            ?.trim()
            ?.removeSurrounding("\"")
            ?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }

        return WifiSsidProbe(
            wifiConnected = true,
            ssid = cleanSsid,
            locationPermissionGranted = true,
        )
    }

    private fun probeCharging(context: Context): Pair<Boolean, String> {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = plugged != 0 ||
            status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val detail = when {
            (plugged and BatteryManager.BATTERY_PLUGGED_AC) != 0 -> "AC充電中"
            (plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0 -> "ワイヤレス充電中"
            (plugged and BatteryManager.BATTERY_PLUGGED_USB) != 0 -> "USB充電中"
            isCharging -> "充電中"
            else -> "非充電"
        }
        return isCharging to detail
    }

    private suspend fun probeStillnessSingleShot(context: Context): Pair<Boolean, String> {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?: return true to "加速度センサー非搭載のためパス"

        val magnitudes = mutableListOf<Float>()
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                synchronized(magnitudes) {
                    magnitudes.add(sqrt(x * x + y * y + z * z))
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        return try {
            sensorManager.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_NORMAL)
            delay(STILLNESS_SAMPLE_DURATION_MS)
            val samples = synchronized(magnitudes) { magnitudes.toList() }
            if (samples.size < 2) {
                true to "静止と判定"
            } else {
                val mean = samples.average().toFloat()
                val maxDelta = samples.maxOf { abs(it - mean) }
                val still = maxDelta <= STILLNESS_MAX_DELTA_THRESHOLD
                val text = if (still) {
                    "静止中 (揺れ %.2f m/s²)".format(maxDelta)
                } else {
                    "移動・振動を検知 (揺れ %.2f m/s²)".format(maxDelta)
                }
                still to text
            }
        } finally {
            sensorManager.unregisterListener(listener)
        }
    }
}
