package com.imin.brightnesslock

import android.content.Context
import android.content.SharedPreferences
import kotlin.math.floor

/**
 * Manages persisted configuration and interlock telemetry for the brightness cap
 * and app access password.
 */
object BrightnessPrefs {

    private const val PREFS_NAME = "interlock_brightness_prefs"

    private const val KEY_LOCK_ENABLED = "lock_enabled"
    private const val KEY_PIN_ENABLED = "pin_enabled"
    private const val KEY_APP_PASSWORD = "app_password"
    private const val KEY_MAX_PERCENT = "max_brightness_percent"
    private const val KEY_CLAMP_COUNT = "clamp_count"
    private const val KEY_LAST_CLAMP_TIME = "last_clamp_time"
    private const val KEY_LAST_CLAMP_FROM = "last_clamp_from"

    const val DEFAULT_PASSWORD = "1891"
    const val DEFAULT_MAX_PERCENT = 70
    const val MIN_CONFIGURABLE_PERCENT = 10
    const val MAX_CONFIGURABLE_PERCENT = 100
    const val MIN_BRIGHTNESS_VALUE = 10
    const val SYSTEM_MAX_VALUE = 255

    private fun prefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun isLockEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_LOCK_ENABLED, true)
    }

    fun setLockEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_LOCK_ENABLED, enabled).apply()
    }

    fun isPinEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_PIN_ENABLED, true)
    }

    fun setPinEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_PIN_ENABLED, enabled).apply()
    }

    fun getPassword(context: Context): String {
        return prefs(context).getString(KEY_APP_PASSWORD, DEFAULT_PASSWORD) ?: DEFAULT_PASSWORD
    }

    fun setPassword(context: Context, password: String) {
        prefs(context).edit().putString(KEY_APP_PASSWORD, password).apply()
    }

    fun verifyPassword(context: Context, input: String): Boolean {
        return input == getPassword(context)
    }

    fun getMaxPercent(context: Context): Int {
        return prefs(context)
            .getInt(KEY_MAX_PERCENT, DEFAULT_MAX_PERCENT)
            .coerceIn(MIN_CONFIGURABLE_PERCENT, MAX_CONFIGURABLE_PERCENT)
    }

    fun setMaxPercent(context: Context, percent: Int) {
        val safePercent = percent.coerceIn(MIN_CONFIGURABLE_PERCENT, MAX_CONFIGURABLE_PERCENT)
        prefs(context).edit().putInt(KEY_MAX_PERCENT, safePercent).apply()
    }

    /**
     * Converts the configured percentage cap to a raw Android brightness value (0..255).
     * Uses floor so 70% maps to 178 (69.8%), never exceeding the configured threshold.
     */
    fun getMaxBrightnessRaw(context: Context): Int {
        val percent = getMaxPercent(context)
        if (percent >= 100) return SYSTEM_MAX_VALUE
        return floor((percent / 100.0) * SYSTEM_MAX_VALUE)
            .toInt()
            .coerceIn(MIN_BRIGHTNESS_VALUE, SYSTEM_MAX_VALUE)
    }

    fun getClampCount(context: Context): Int {
        return prefs(context).getInt(KEY_CLAMP_COUNT, 0)
    }

    fun getLastClampTime(context: Context): Long {
        return prefs(context).getLong(KEY_LAST_CLAMP_TIME, 0L)
    }

    fun getLastClampFrom(context: Context): Int {
        return prefs(context).getInt(KEY_LAST_CLAMP_FROM, -1)
    }

    fun recordClampEvent(context: Context, previousRawValue: Int) {
        val current = getClampCount(context)
        prefs(context).edit()
            .putInt(KEY_CLAMP_COUNT, current + 1)
            .putLong(KEY_LAST_CLAMP_TIME, System.currentTimeMillis())
            .putInt(KEY_LAST_CLAMP_FROM, previousRawValue)
            .apply()
    }

    fun resetClampStats(context: Context) {
        prefs(context).edit()
            .putInt(KEY_CLAMP_COUNT, 0)
            .putLong(KEY_LAST_CLAMP_TIME, 0L)
            .putInt(KEY_LAST_CLAMP_FROM, -1)
            .apply()
    }
}
