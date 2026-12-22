package com.imin.brightnesslock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Restarts the brightness interlock service automatically when the POS tablet boots
 * or when the app package is updated.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        if (BrightnessPrefs.isLockEnabled(context)) {
            BrightnessLockService.start(context)
        }
    }
}
