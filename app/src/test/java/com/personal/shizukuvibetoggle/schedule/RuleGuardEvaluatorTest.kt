package com.personal.shizukuvibetoggle.schedule

import com.personal.shizukuvibetoggle.model.ChargingCondition
import com.personal.shizukuvibetoggle.model.RuleGuardConfig
import com.personal.shizukuvibetoggle.model.ScreenCondition
import com.personal.shizukuvibetoggle.model.WifiCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleGuardEvaluatorTest {

    @Test
    fun evaluateSnapshot_passesWhenAllConditionsMatch() {
        val guard = RuleGuardConfig(
            chargingCondition = ChargingCondition.CHARGING_ONLY,
            wifiCondition = WifiCondition.CONNECTED_ONLY,
            requiredSsid = "Home-5G",
            screenCondition = ScreenCondition.SCREEN_OFF_ONLY,
            requireDeviceStill = true,
        )
        val state = DeviceGuardSnapshot(
            isCharging = true,
            chargingDetail = "AC充電中",
            wifiConnected = true,
            wifiSsid = "home-5g",
            locationPermissionGranted = true,
            isScreenInteractive = false,
            isDeviceStill = true,
            stillnessDetail = "静止中 (揺れ 0.05 m/s²)",
        )

        val result = RuleGuardEvaluator.evaluateSnapshot(guard, state)

        assertTrue(result.passed)
        assertTrue(result.failedReasons.isEmpty())
    }

    @Test
    fun evaluateSnapshot_reportsAllFailedReasonsWhenMultipleConditionsFail() {
        val guard = RuleGuardConfig(
            chargingCondition = ChargingCondition.CHARGING_ONLY,
            wifiCondition = WifiCondition.CONNECTED_ONLY,
            requiredSsid = "Home-5G",
            screenCondition = ScreenCondition.SCREEN_OFF_ONLY,
            requireDeviceStill = true,
        )
        val state = DeviceGuardSnapshot(
            isCharging = false,
            chargingDetail = "非充電",
            wifiConnected = false,
            wifiSsid = null,
            locationPermissionGranted = true,
            isScreenInteractive = true,
            isDeviceStill = false,
            stillnessDetail = "移動・振動を検知",
        )

        val result = RuleGuardEvaluator.evaluateSnapshot(guard, state)

        assertFalse(result.passed)
        assertEquals(5, result.failedReasons.size)
        val summary = result.failureSummary()
        assertTrue(summary.contains("充電中のみ"))
        assertTrue(summary.contains("Wi-Fi接続中のみ"))
        assertTrue(summary.contains("指定SSID(Home-5G)"))
        assertTrue(summary.contains("画面消灯中のみ"))
        assertTrue(summary.contains("静止判定未達"))
    }

    @Test
    fun evaluateSnapshot_failsSsidGuardWhenLocationPermissionMissing() {
        val guard = RuleGuardConfig(requiredSsid = "HomeWifi")
        val state = DeviceGuardSnapshot(
            isCharging = false,
            wifiConnected = true,
            wifiSsid = null,
            locationPermissionGranted = false,
            isScreenInteractive = false,
        )

        val result = RuleGuardEvaluator.evaluateSnapshot(guard, state)

        assertFalse(result.passed)
        assertTrue(result.failureSummary().contains("位置情報権限が未許可"))
    }

    @Test
    fun evaluateSnapshot_supportsNotChargingAndWifiDisconnectedGuards() {
        val guard = RuleGuardConfig(
            chargingCondition = ChargingCondition.NOT_CHARGING_ONLY,
            wifiCondition = WifiCondition.DISCONNECTED_ONLY,
        )

        val passState = DeviceGuardSnapshot(
            isCharging = false,
            wifiConnected = false,
            isScreenInteractive = true,
        )
        assertTrue(RuleGuardEvaluator.evaluateSnapshot(guard, passState).passed)

        val failState = DeviceGuardSnapshot(
            isCharging = true,
            wifiConnected = true,
            isScreenInteractive = true,
        )
        val failResult = RuleGuardEvaluator.evaluateSnapshot(guard, failState)
        assertFalse(failResult.passed)
        assertEquals(2, failResult.failedReasons.size)
    }
}
