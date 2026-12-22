package com.imin.brightnesslock

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.SeekBar
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.imin.brightnesslock.databinding.ActivityMainBinding
import com.imin.brightnesslock.databinding.DialogPinBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.floor

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val uiHandler = Handler(Looper.getMainLooper())
    private var isUserDraggingSlider = false
    private var isUserDraggingCapSlider = false
    private var suppressSwitchListener = false
    private var statusReceiverRegistered = false
    private var isSessionUnlocked = false
    private var skipNextRelock = false
    private var pendingCapPercent = BrightnessPrefs.DEFAULT_MAX_PERCENT

    private val timeFormat = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault())

    private val statusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshUi()
        }
    }

    private val periodicRefresh = object : Runnable {
        override fun run() {
            if (!isUserDraggingSlider) {
                refreshUi()
            }
            uiHandler.postDelayed(this, 1500L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        pendingCapPercent = BrightnessPrefs.getMaxPercent(this)
        isSessionUnlocked = !BrightnessPrefs.isPinEnabled(this)

        setupLoginGate()
        setupControls()
        ensureServiceState()
        updateLockOverlay()
        refreshUi()
    }

    override fun onResume() {
        super.onResume()
        if (!statusReceiverRegistered) {
            val filter = IntentFilter(BrightnessLockService.ACTION_STATUS_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(statusReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(statusReceiver, filter)
            }
            statusReceiverRegistered = true
        }
        skipNextRelock = false
        ensureServiceState()
        updateLockOverlay()
        refreshUi()
        uiHandler.post(periodicRefresh)
    }

    override fun onPause() {
        super.onPause()
        uiHandler.removeCallbacks(periodicRefresh)
        if (statusReceiverRegistered) {
            try {
                unregisterReceiver(statusReceiver)
            } catch (_: IllegalArgumentException) {
            }
            statusReceiverRegistered = false
        }
    }

    override fun onStop() {
        super.onStop()
        // Re-lock whenever the user leaves the app (unless opening a settings screen we launched).
        if (!skipNextRelock && BrightnessPrefs.isPinEnabled(this)) {
            isSessionUnlocked = false
            updateLockOverlay()
        }
    }

    private fun setupLoginGate() {
        binding.btnLogin.setOnClickListener {
            attemptLogin()
        }

        binding.etLoginPassword.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                attemptLogin()
                true
            } else {
                false
            }
        }

        binding.btnLockApp.setOnClickListener {
            if (BrightnessPrefs.isPinEnabled(this)) {
                isSessionUnlocked = false
                binding.etLoginPassword.setText("")
                binding.tilLoginPassword.error = null
                updateLockOverlay()
            } else {
                Toast.makeText(
                    this,
                    "Aktifkan Password Masuk Aplikasi terlebih dahulu.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun attemptLogin() {
        val input = binding.etLoginPassword.text?.toString()?.trim().orEmpty()
        if (BrightnessPrefs.verifyPassword(this, input)) {
            isSessionUnlocked = true
            binding.tilLoginPassword.error = null
            binding.etLoginPassword.setText("")
            hideKeyboard(binding.etLoginPassword)
            updateLockOverlay()
            refreshUi()
        } else {
            binding.tilLoginPassword.error = getString(R.string.login_error_wrong)
        }
    }

    private fun updateLockOverlay() {
        val showLock = BrightnessPrefs.isPinEnabled(this) && !isSessionUnlocked
        binding.lockOverlay.visibility = if (showLock) View.VISIBLE else View.GONE
        binding.btnLockApp.visibility =
            if (BrightnessPrefs.isPinEnabled(this)) View.VISIBLE else View.GONE
    }

    private fun hideKeyboard(view: View) {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(view.windowToken, 0)
    }

    private fun setupControls() {
        binding.btnToggleLock.setOnClickListener {
            val currentlyEnabled = BrightnessPrefs.isLockEnabled(this)
            if (currentlyEnabled) {
                if (BrightnessPrefs.isPinEnabled(this)) {
                    showVerifyPinDialog {
                        setLockEnabled(false)
                    }
                } else {
                    setLockEnabled(false)
                }
            } else {
                if (!BrightnessController.canWriteSettings(this)) {
                    Toast.makeText(this, R.string.toast_need_write_perm, Toast.LENGTH_LONG).show()
                    openWriteSettingsPermission()
                    return@setOnClickListener
                }
                setLockEnabled(true)
            }
        }

        binding.btnApplyNow.setOnClickListener {
            if (!BrightnessController.canWriteSettings(this)) {
                Toast.makeText(this, R.string.toast_need_write_perm, Toast.LENGTH_LONG).show()
                openWriteSettingsPermission()
                return@setOnClickListener
            }
            val maxPercent = BrightnessPrefs.getMaxPercent(this)
            val maxRaw = BrightnessPrefs.getMaxBrightnessRaw(this)
            val success = BrightnessController.setSystemBrightness(
                context = this,
                targetRaw = maxRaw,
                enforceCap = true
            )
            if (success) {
                Toast.makeText(
                    this,
                    getString(R.string.toast_clamped_now, maxPercent, maxRaw),
                    Toast.LENGTH_SHORT
                ).show()
            }
            refreshUi()
        }

        binding.btnOpenDisplaySettings.setOnClickListener {
            skipNextRelock = true
            try {
                startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }

        binding.btnWritePermission.setOnClickListener {
            openWriteSettingsPermission()
        }

        binding.btnBatteryPermission.setOnClickListener {
            requestIgnoreBatteryOptimization()
        }

        binding.switchPinGuard.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchListener) return@setOnCheckedChangeListener
            if (!isChecked) {
                showVerifyPinDialog(
                    onCancel = {
                        suppressSwitchListener = true
                        binding.switchPinGuard.isChecked = true
                        suppressSwitchListener = false
                    }
                ) {
                    BrightnessPrefs.setPinEnabled(this, false)
                    isSessionUnlocked = true
                    updateLockOverlay()
                    refreshUi()
                }
            } else {
                BrightnessPrefs.setPinEnabled(this, true)
                isSessionUnlocked = true
                updateLockOverlay()
                refreshUi()
            }
        }

        binding.btnChangePin.setOnClickListener {
            showVerifyPinDialog {
                showChangePinDialog()
            }
        }

        binding.btnResetStats.setOnClickListener {
            BrightnessPrefs.resetClampStats(this)
            refreshUi()
        }

        // Safe brightness adjustment slider (10% .. maxPercent)
        binding.seekBrightness.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val maxPercent = BrightnessPrefs.getMaxPercent(this@MainActivity)
                val maxRaw = BrightnessPrefs.getMaxBrightnessRaw(this@MainActivity)
                val targetPercent = (BrightnessPrefs.MIN_CONFIGURABLE_PERCENT + progress)
                    .coerceIn(BrightnessPrefs.MIN_CONFIGURABLE_PERCENT, maxPercent)
                val targetRaw = BrightnessController.percentToRaw(targetPercent)
                    .coerceAtMost(maxRaw)
                binding.tvBrightnessPercent.text = "$targetPercent%"
                binding.tvBrightnessRaw.text = "Nilai sistem: $targetRaw / 255"
                binding.pbBrightness.progress = targetPercent
                if (BrightnessController.canWriteSettings(this@MainActivity)) {
                    BrightnessController.setSystemBrightness(
                        context = this@MainActivity,
                        targetRaw = targetRaw,
                        enforceCap = true
                    )
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                isUserDraggingSlider = true
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                isUserDraggingSlider = false
                if (!BrightnessController.canWriteSettings(this@MainActivity)) {
                    Toast.makeText(
                        this@MainActivity,
                        R.string.toast_need_write_perm,
                        Toast.LENGTH_SHORT
                    ).show()
                }
                refreshUi()
            }
        })

        // Max brightness cap configuration slider (10% .. 100%)
        binding.seekMaxCap.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                pendingCapPercent = (BrightnessPrefs.MIN_CONFIGURABLE_PERCENT + progress)
                    .coerceIn(
                        BrightnessPrefs.MIN_CONFIGURABLE_PERCENT,
                        BrightnessPrefs.MAX_CONFIGURABLE_PERCENT
                    )
                updateCapPreview()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                isUserDraggingCapSlider = true
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                isUserDraggingCapSlider = false
            }
        })

        binding.btnPreset50.setOnClickListener { selectCapPreset(50) }
        binding.btnPreset60.setOnClickListener { selectCapPreset(60) }
        binding.btnPreset70.setOnClickListener { selectCapPreset(70) }
        binding.btnPreset80.setOnClickListener { selectCapPreset(80) }
        binding.btnPreset100.setOnClickListener { selectCapPreset(100) }

        binding.btnSaveCap.setOnClickListener {
            BrightnessPrefs.setMaxPercent(this, pendingCapPercent)
            val newPercent = BrightnessPrefs.getMaxPercent(this)
            val newRaw = BrightnessPrefs.getMaxBrightnessRaw(this)
            if (BrightnessPrefs.isLockEnabled(this) && BrightnessController.canWriteSettings(this)) {
                BrightnessController.enforceMaxCap(this)
                BrightnessLockService.enforceNow(this)
            }
            Toast.makeText(
                this,
                getString(R.string.toast_cap_saved, newPercent, newRaw),
                Toast.LENGTH_SHORT
            ).show()
            refreshUi()
        }
    }

    private fun selectCapPreset(percent: Int) {
        pendingCapPercent = percent.coerceIn(
            BrightnessPrefs.MIN_CONFIGURABLE_PERCENT,
            BrightnessPrefs.MAX_CONFIGURABLE_PERCENT
        )
        binding.seekMaxCap.progress = pendingCapPercent - BrightnessPrefs.MIN_CONFIGURABLE_PERCENT
        updateCapPreview()
    }

    private fun updateCapPreview() {
        val rawPreview = if (pendingCapPercent >= 100) {
            BrightnessPrefs.SYSTEM_MAX_VALUE
        } else {
            floor((pendingCapPercent / 100.0) * BrightnessPrefs.SYSTEM_MAX_VALUE).toInt()
        }
        binding.tvCapSelected.text = getString(
            R.string.label_cap_selected,
            pendingCapPercent,
            rawPreview
        )
        highlightPresetButton(binding.btnPreset50, pendingCapPercent == 50)
        highlightPresetButton(binding.btnPreset60, pendingCapPercent == 60)
        highlightPresetButton(binding.btnPreset70, pendingCapPercent == 70)
        highlightPresetButton(binding.btnPreset80, pendingCapPercent == 80)
        highlightPresetButton(binding.btnPreset100, pendingCapPercent == 100)
    }

    private fun highlightPresetButton(button: MaterialButton, selected: Boolean) {
        if (selected) {
            button.strokeColor = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.brand_primary))
            button.setTextColor(ContextCompat.getColor(this, R.color.brand_primary))
            button.strokeWidth = (2 * resources.displayMetrics.density).toInt()
        } else {
            button.strokeColor = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.border_subtle))
            button.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
            button.strokeWidth = (1 * resources.displayMetrics.density).toInt()
        }
    }

    private fun setLockEnabled(enabled: Boolean) {
        BrightnessPrefs.setLockEnabled(this, enabled)
        if (enabled) {
            BrightnessLockService.start(this)
            BrightnessController.enforceMaxCap(this)
        } else {
            BrightnessLockService.stop(this)
        }
        refreshUi()
    }

    private fun ensureServiceState() {
        if (BrightnessPrefs.isLockEnabled(this) && BrightnessController.canWriteSettings(this)) {
            if (!BrightnessLockService.isRunning) {
                BrightnessLockService.start(this)
            } else {
                BrightnessLockService.enforceNow(this)
            }
        }
    }

    private fun openWriteSettingsPermission() {
        skipNextRelock = true
        val intent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:$packageName")
        )
        try {
            startActivity(intent)
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    @SuppressLint("BatteryLife")
    private fun requestIgnoreBatteryOptimization() {
        if (BrightnessController.isBatteryOptimizationIgnored(this)) {
            return
        }
        skipNextRelock = true
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:$packageName")
        )
        try {
            startActivity(intent)
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun refreshUi() {
        val canWrite = BrightnessController.canWriteSettings(this)
        val batteryIgnored = BrightnessController.isBatteryOptimizationIgnored(this)
        val lockEnabled = BrightnessPrefs.isLockEnabled(this)
        val pinEnabled = BrightnessPrefs.isPinEnabled(this)
        val maxPercent = BrightnessPrefs.getMaxPercent(this)
        val maxRaw = BrightnessPrefs.getMaxBrightnessRaw(this)

        // Header & dynamic cap labels
        binding.tvHeaderCapBadge.text = "MAX $maxPercent%"
        binding.tvMaxCapLabel.text = getString(R.string.label_max_cap, maxPercent, maxRaw)
        binding.tvCapMeterRight.text = getString(R.string.label_cap_meter_right, maxPercent)
        binding.tvSliderTitle.text = getString(R.string.label_slider_title, maxPercent)
        binding.btnApplyNow.text = getString(R.string.btn_apply_now, maxPercent)
        binding.tvClampCountLabel.text = getString(R.string.label_clamp_count, maxPercent)

        // Position red threshold marker dynamically
        val capParams = binding.viewCapLine.layoutParams as? ConstraintLayout.LayoutParams
        if (capParams != null) {
            capParams.horizontalBias = (maxPercent / 100f).coerceIn(0.1f, 1.0f)
            binding.viewCapLine.layoutParams = capParams
        }

        // 1. Status hero banner
        when {
            !canWrite -> {
                binding.cardStatus.setBackgroundResource(R.drawable.bg_status_warning)
                binding.tvStatusTitle.text = getString(R.string.status_perm_title)
                binding.tvStatusTitle.setTextColor(ContextCompat.getColor(this, R.color.status_warning_text))
                binding.tvStatusDesc.text = getString(R.string.status_perm_desc, maxPercent)
                binding.tvStatusDesc.setTextColor(ContextCompat.getColor(this, R.color.status_warning_text))
                binding.btnToggleLock.text = getString(R.string.btn_grant)
                binding.btnToggleLock.setBackgroundColor(ContextCompat.getColor(this, R.color.status_warning_badge))
            }
            lockEnabled -> {
                binding.cardStatus.setBackgroundResource(R.drawable.bg_status_active)
                binding.tvStatusTitle.text = getString(R.string.status_active_title)
                binding.tvStatusTitle.setTextColor(ContextCompat.getColor(this, R.color.status_active_text))
                binding.tvStatusDesc.text = getString(R.string.status_active_desc, maxPercent, maxRaw)
                binding.tvStatusDesc.setTextColor(ContextCompat.getColor(this, R.color.status_active_text))
                binding.btnToggleLock.text = getString(R.string.btn_disable_lock)
                binding.btnToggleLock.setBackgroundColor(ContextCompat.getColor(this, R.color.status_active_badge))
            }
            else -> {
                binding.cardStatus.setBackgroundResource(R.drawable.bg_status_paused)
                binding.tvStatusTitle.text = getString(R.string.status_paused_title)
                binding.tvStatusTitle.setTextColor(ContextCompat.getColor(this, R.color.status_paused_text))
                binding.tvStatusDesc.text = getString(R.string.status_paused_desc, maxPercent)
                binding.tvStatusDesc.setTextColor(ContextCompat.getColor(this, R.color.status_paused_text))
                binding.btnToggleLock.text = getString(R.string.btn_enable_lock)
                binding.btnToggleLock.setBackgroundColor(ContextCompat.getColor(this, R.color.status_paused_badge))
            }
        }

        // 2. Brightness readout & safe slider
        val currentRaw = BrightnessController.getCurrentRawBrightness(this)
        val currentPercent = BrightnessController.rawToPercent(currentRaw)
        binding.tvBrightnessPercent.text = "$currentPercent%"
        binding.tvBrightnessRaw.text = "Nilai sistem: $currentRaw / 255"
        binding.pbBrightness.progress = currentPercent.coerceIn(0, 100)

        val progressColor = if (currentRaw > maxRaw) {
            ContextCompat.getColor(this, R.color.cap_marker)
        } else {
            ContextCompat.getColor(this, R.color.brand_accent)
        }
        binding.pbBrightness.progressTintList = ColorStateList.valueOf(progressColor)

        val safeMaxOffset = (maxPercent - BrightnessPrefs.MIN_CONFIGURABLE_PERCENT).coerceAtLeast(0)
        binding.seekBrightness.max = safeMaxOffset
        if (!isUserDraggingSlider) {
            val sliderProgress = (currentPercent - BrightnessPrefs.MIN_CONFIGURABLE_PERCENT)
                .coerceIn(0, safeMaxOffset)
            binding.seekBrightness.progress = sliderProgress
        }
        binding.seekBrightness.isEnabled = canWrite

        // Keep cap setup slider synced when user isn't dragging it
        if (!isUserDraggingCapSlider) {
            binding.seekMaxCap.progress = (pendingCapPercent - BrightnessPrefs.MIN_CONFIGURABLE_PERCENT)
                .coerceIn(0, BrightnessPrefs.MAX_CONFIGURABLE_PERCENT - BrightnessPrefs.MIN_CONFIGURABLE_PERCENT)
            updateCapPreview()
        }

        // 3. Permission buttons
        if (canWrite) {
            binding.btnWritePermission.text = getString(R.string.btn_granted)
            binding.btnWritePermission.setBackgroundColor(
                ContextCompat.getColor(this, R.color.status_active_badge)
            )
        } else {
            binding.btnWritePermission.text = getString(R.string.btn_grant)
            binding.btnWritePermission.setBackgroundColor(
                ContextCompat.getColor(this, R.color.status_warning_badge)
            )
        }

        if (batteryIgnored) {
            binding.btnBatteryPermission.text = getString(R.string.btn_granted)
            binding.btnBatteryPermission.setBackgroundColor(
                ContextCompat.getColor(this, R.color.status_active_badge)
            )
        } else {
            binding.btnBatteryPermission.text = getString(R.string.btn_allow_battery)
            binding.btnBatteryPermission.setBackgroundColor(
                ContextCompat.getColor(this, R.color.status_warning_badge)
            )
        }

        suppressSwitchListener = true
        binding.switchPinGuard.isChecked = pinEnabled
        suppressSwitchListener = false

        // 4. Device info & telemetry
        binding.tvDeviceModel.text = BrightnessController.getDeviceLabel()
        binding.tvAndroidVersion.text = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        binding.tvServiceState.text = if (BrightnessLockService.isRunning) {
            getString(R.string.state_running)
        } else {
            getString(R.string.state_stopped)
        }
        binding.tvServiceState.setTextColor(
            ContextCompat.getColor(
                this,
                if (BrightnessLockService.isRunning) R.color.status_active_text else R.color.text_secondary
            )
        )

        val autoOn = BrightnessController.isAutoBrightnessEnabled(this)
        binding.tvAutoMode.text = if (autoOn) getString(R.string.state_on) else getString(R.string.state_off)
        binding.tvAutoMode.setTextColor(
            ContextCompat.getColor(this, if (autoOn) R.color.status_warning_text else R.color.text_primary)
        )

        val clampCount = BrightnessPrefs.getClampCount(this)
        binding.tvClampCount.text = clampCount.toString()

        val lastTime = BrightnessPrefs.getLastClampTime(this)
        val lastFrom = BrightnessPrefs.getLastClampFrom(this)
        binding.tvLastClamp.text = if (lastTime > 0L && lastFrom >= 0) {
            getString(
                R.string.last_clamp_format,
                timeFormat.format(Date(lastTime)),
                BrightnessController.rawToPercent(lastFrom)
            )
        } else {
            getString(R.string.state_never)
        }
    }

    private fun showVerifyPinDialog(onCancel: (() -> Unit)? = null, onSuccess: () -> Unit) {
        val dialogBinding = DialogPinBinding.inflate(LayoutInflater.from(this))
        dialogBinding.tvPinMessage.text = getString(R.string.pin_dialog_verify_desc)

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.pin_dialog_verify_title)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.btn_confirm, null)
            .setNegativeButton(R.string.btn_cancel) { _, _ -> onCancel?.invoke() }
            .setOnCancelListener { onCancel?.invoke() }
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val input = dialogBinding.etPin.text?.toString()?.trim().orEmpty()
                if (BrightnessPrefs.verifyPassword(this, input)) {
                    dialog.dismiss()
                    onSuccess()
                } else {
                    dialogBinding.tilPin.error = getString(R.string.pin_error_wrong)
                }
            }
        }
        dialog.show()
    }

    private fun showChangePinDialog() {
        val dialogBinding = DialogPinBinding.inflate(LayoutInflater.from(this))
        dialogBinding.tvPinMessage.text = getString(R.string.pin_dialog_change_desc)

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.pin_dialog_change_title)
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.btn_confirm, null)
            .setNegativeButton(R.string.btn_cancel, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val newPassword = dialogBinding.etPin.text?.toString()?.trim().orEmpty()
                if (newPassword.length in 4..8 && newPassword.all { it.isDigit() }) {
                    BrightnessPrefs.setPassword(this, newPassword)
                    Toast.makeText(this, R.string.pin_changed_toast, Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                } else {
                    dialogBinding.tilPin.error = getString(R.string.pin_error_length)
                }
            }
        }
        dialog.show()
    }
}
