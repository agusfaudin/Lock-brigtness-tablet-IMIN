package com.imin.brightnesslock

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import kotlin.math.roundToInt

/**
 * Handles reading, clamping, and writing Android system brightness settings.
 * Optimized for iMin D1 Pro and iMin D1 Lite running Android 11 (API 30).
 */
object BrightnessController {

    const val SYSTEM_MAX_VALUE = BrightnessPrefs.SYSTEM_MAX_VALUE

    data class EnforceResult(
        val clamped: Boolean,
        val autoModeDisabled: Boolean,
        val previousRaw: Int,
        val newRaw: Int,
        val maxPercent: Int,
        val maxRaw: Int
    )

    fun canWriteSettings(context: Context): Boolean {
        return Settings.System.canWrite(context)
    }

    fun isBatteryOptimizationIgnored(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun getCurrentRawBrightness(context: Context): Int {
        return try {
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS
            ).coerceIn(0, SYSTEM_MAX_VALUE)
        } catch (e: Settings.SettingNotFoundException) {
            BrightnessPrefs.getMaxBrightnessRaw(context)
        }
    }

    fun isAutoBrightnessEnabled(context: Context): Boolean {
        return try {
            Settings.System.getInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE
            ) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        } catch (e: Settings.SettingNotFoundException) {
            false
        }
    }

    fun rawToPercent(raw: Int): Int {
        return ((raw.coerceIn(0, SYSTEM_MAX_VALUE) * 100f) / SYSTEM_MAX_VALUE).roundToInt()
    }

    fun percentToRaw(percent: Int): Int {
        val clampedPercent = percent.coerceIn(0, 100)
        return ((clampedPercent / 100f) * SYSTEM_MAX_VALUE).roundToInt()
    }

    fun setSystemBrightness(context: Context, targetRaw: Int, enforceCap: Boolean): Boolean {
        if (!canWriteSettings(context)) return false
        val maxRaw = BrightnessPrefs.getMaxBrightnessRaw(context)
        val safeValue = if (enforceCap) {
            targetRaw.coerceIn(BrightnessPrefs.MIN_BRIGHTNESS_VALUE, maxRaw)
        } else {
            targetRaw.coerceIn(BrightnessPrefs.MIN_BRIGHTNESS_VALUE, SYSTEM_MAX_VALUE)
        }

        return try {
            if (enforceCap && isAutoBrightnessEnabled(context)) {
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                )
            }
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                safeValue
            )
            true
        } catch (e: SecurityException) {
            false
        } catch (e: IllegalArgumentException) {
            false
        }
    }

    /**
     * Enforces the configured maximum brightness cap and disables auto-brightness
     * so the system cannot bypass the limit.
     */
    fun enforceMaxCap(context: Context): EnforceResult {
        val maxPercent = BrightnessPrefs.getMaxPercent(context)
        val maxRaw = BrightnessPrefs.getMaxBrightnessRaw(context)
        val currentRaw = getCurrentRawBrightness(context)
        if (!canWriteSettings(context)) {
            return EnforceResult(
                clamped = false,
                autoModeDisabled = false,
                previousRaw = currentRaw,
                newRaw = currentRaw,
                maxPercent = maxPercent,
                maxRaw = maxRaw
            )
        }

        var autoDisabled = false
        var clamped = false
        var resultingRaw = currentRaw

        try {
            if (isAutoBrightnessEnabled(context)) {
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                )
                autoDisabled = true
            }

            if (currentRaw > maxRaw) {
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    maxRaw
                )
                resultingRaw = maxRaw
                clamped = true
                BrightnessPrefs.recordClampEvent(context, currentRaw)
            }
        } catch (_: SecurityException) {
            // Permission revoked mid-execution; UI reflects current state.
        } catch (_: IllegalArgumentException) {
            // Ignore malformed provider write on OEM ROM edge cases.
        }

        return EnforceResult(
            clamped = clamped,
            autoModeDisabled = autoDisabled,
            previousRaw = currentRaw,
            newRaw = resultingRaw,
            maxPercent = maxPercent,
            maxRaw = maxRaw
        )
    }

    fun getDeviceLabel(): String {
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        return if (model.startsWith(manufacturer, ignoreCase = true)) {
            model
        } else {
            "$manufacturer $model".trim()
        }
    }
}
