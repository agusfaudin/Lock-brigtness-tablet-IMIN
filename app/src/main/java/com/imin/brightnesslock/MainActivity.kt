package com.imin.brightnesslock

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToInt

private val BrandPrimary = Color(0xFF0F5132)
private val BrandAccent = Color(0xFF10B981)
private val BgScreen = Color(0xFFF3F5F8)
private val BorderSubtle = Color(0xFFDFE5EC)
private val TextPrimary = Color(0xFF0F172A)
private val TextSecondary = Color(0xFF475569)
private val StatusActiveBg = Color(0xFFECFDF5)
private val StatusActiveBorder = Color(0xFFA7F3D0)
private val StatusActiveText = Color(0xFF065F46)
private val StatusActiveBadge = Color(0xFF059669)
private val StatusWarningBg = Color(0xFFFFFBEB)
private val StatusWarningBorder = Color(0xFFFDE68A)
private val StatusWarningText = Color(0xFF92400E)
private val StatusWarningBadge = Color(0xFFD97706)
private val StatusPausedBg = Color(0xFFF1F5F9)
private val StatusPausedBorder = Color(0xFFCBD5E1)
private val StatusPausedText = Color(0xFF334155)
private val StatusPausedBadge = Color(0xFF475569)
private val CapMarkerRed = Color(0xFFDC2626)

class MainActivity : ComponentActivity() {

    private var isSessionUnlockedState = mutableStateOf(false)
    private var skipNextRelock = false

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        ensureBackgroundServiceStarted()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isSessionUnlockedState.value = !BrightnessPrefs.isPinEnabled(this)

        ensureBackgroundServiceStarted()

        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = BrandPrimary,
                    secondary = BrandAccent,
                    background = BgScreen,
                    surface = Color.White,
                    onPrimary = Color.White,
                    onBackground = TextPrimary,
                    onSurface = TextPrimary
                )
            ) {
                BrightnessLockApp(
                    isSessionUnlocked = isSessionUnlockedState.value,
                    onUnlock = { isSessionUnlockedState.value = true },
                    onLock = { isSessionUnlockedState.value = false },
                    onOpenExternalSettings = { skipNextRelock = true }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        skipNextRelock = false
        if (!BrightnessPrefs.isPinEnabled(this)) {
            isSessionUnlockedState.value = true
        }
        ensureBackgroundServiceStarted()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !skipNextRelock && BrightnessPrefs.isPinEnabled(this)) {
            isSessionUnlockedState.value = false
        }
    }

    private fun ensureBackgroundServiceStarted() {
        if (!BrightnessPrefs.isLockEnabled(this) || !BrightnessController.canWriteSettings(this)) {
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        if (!BrightnessLockService.isRunning) {
            BrightnessLockService.start(this)
        } else {
            BrightnessLockService.enforceNow(this)
        }
    }
}

private data class BrightnessUiSnapshot(
    val canWrite: Boolean,
    val batteryIgnored: Boolean,
    val lockEnabled: Boolean,
    val pinEnabled: Boolean,
    val maxPercent: Int,
    val maxRaw: Int,
    val currentRaw: Int,
    val currentPercent: Int,
    val autoBrightness: Boolean,
    val serviceRunning: Boolean,
    val clampCount: Int,
    val lastClampTime: Long,
    val lastClampFrom: Int
)

private fun readSnapshot(context: android.content.Context): BrightnessUiSnapshot {
    val currentRaw = BrightnessController.getCurrentRawBrightness(context)
    return BrightnessUiSnapshot(
        canWrite = BrightnessController.canWriteSettings(context),
        batteryIgnored = BrightnessController.isBatteryOptimizationIgnored(context),
        lockEnabled = BrightnessPrefs.isLockEnabled(context),
        pinEnabled = BrightnessPrefs.isPinEnabled(context),
        maxPercent = BrightnessPrefs.getMaxPercent(context),
        maxRaw = BrightnessPrefs.getMaxBrightnessRaw(context),
        currentRaw = currentRaw,
        currentPercent = BrightnessController.rawToPercent(currentRaw),
        autoBrightness = BrightnessController.isAutoBrightnessEnabled(context),
        serviceRunning = BrightnessLockService.isRunning,
        clampCount = BrightnessPrefs.getClampCount(context),
        lastClampTime = BrightnessPrefs.getLastClampTime(context),
        lastClampFrom = BrightnessPrefs.getLastClampFrom(context)
    )
}

@Composable
private fun BrightnessLockApp(
    isSessionUnlocked: Boolean,
    onUnlock: () -> Unit,
    onLock: () -> Unit,
    onOpenExternalSettings: () -> Unit
) {
    val context = LocalContext.current
    var snapshot by remember { mutableStateOf(readSnapshot(context)) }
    var pendingCapPercent by remember { mutableIntStateOf(snapshot.maxPercent) }
    var showVerifyDialog by remember { mutableStateOf(false) }
    var verifyDialogAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showChangePasswordDialog by remember { mutableStateOf(false) }

    // Periodically refresh telemetry so UI mirrors real-time changes from the service.
    LaunchedEffect(Unit) {
        while (true) {
            snapshot = readSnapshot(context)
            delay(1500L)
        }
    }

    if (snapshot.pinEnabled && !isSessionUnlocked) {
        LoginScreen(
            onAuthenticated = {
                snapshot = readSnapshot(context)
                pendingCapPercent = snapshot.maxPercent
                onUnlock()
            }
        )
    } else {
        DashboardScreen(
            snapshot = snapshot,
            pendingCapPercent = pendingCapPercent,
            onPendingCapChange = { pendingCapPercent = it },
            onLockApp = onLock,
            onToggleLock = {
                if (snapshot.lockEnabled) {
                    if (snapshot.pinEnabled) {
                        verifyDialogAction = {
                            BrightnessPrefs.setLockEnabled(context, false)
                            BrightnessLockService.stop(context)
                            snapshot = readSnapshot(context)
                        }
                        showVerifyDialog = true
                    } else {
                        BrightnessPrefs.setLockEnabled(context, false)
                        BrightnessLockService.stop(context)
                        snapshot = readSnapshot(context)
                    }
                } else {
                    if (!snapshot.canWrite) {
                        Toast.makeText(
                            context,
                            "Aktifkan izin Ubah Pengaturan Sistem terlebih dahulu.",
                            Toast.LENGTH_LONG
                        ).show()
                        onOpenExternalSettings()
                        openWriteSettings(context)
                    } else {
                        BrightnessPrefs.setLockEnabled(context, true)
                        BrightnessLockService.start(context)
                        BrightnessController.enforceMaxCap(context)
                        snapshot = readSnapshot(context)
                    }
                }
            },
            onSafeBrightnessChange = { targetPercent ->
                val targetRaw = BrightnessController.percentToRaw(targetPercent)
                    .coerceAtMost(snapshot.maxRaw)
                if (snapshot.canWrite) {
                    BrightnessController.setSystemBrightness(context, targetRaw, enforceCap = true)
                    snapshot = readSnapshot(context)
                }
            },
            onApplyCapNow = {
                if (!snapshot.canWrite) {
                    Toast.makeText(
                        context,
                        "Aktifkan izin Ubah Pengaturan Sistem terlebih dahulu.",
                        Toast.LENGTH_LONG
                    ).show()
                    onOpenExternalSettings()
                    openWriteSettings(context)
                } else {
                    val ok = BrightnessController.setSystemBrightness(
                        context,
                        snapshot.maxRaw,
                        enforceCap = true
                    )
                    if (ok) {
                        Toast.makeText(
                            context,
                            "Kecerahan diatur ke ${snapshot.maxPercent}% (${snapshot.maxRaw}/255).",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    snapshot = readSnapshot(context)
                }
            },
            onSaveCap = {
                BrightnessPrefs.setMaxPercent(context, pendingCapPercent)
                val newPercent = BrightnessPrefs.getMaxPercent(context)
                val newRaw = BrightnessPrefs.getMaxBrightnessRaw(context)
                if (BrightnessPrefs.isLockEnabled(context) && BrightnessController.canWriteSettings(context)) {
                    BrightnessController.enforceMaxCap(context)
                    BrightnessLockService.enforceNow(context)
                }
                Toast.makeText(
                    context,
                    "Batas maksimal diubah menjadi $newPercent% ($newRaw/255).",
                    Toast.LENGTH_SHORT
                ).show()
                snapshot = readSnapshot(context)
            },
            onOpenDisplaySettings = {
                onOpenExternalSettings()
                try {
                    context.startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))
                } catch (_: Exception) {
                    context.startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            },
            onGrantWritePermission = {
                onOpenExternalSettings()
                openWriteSettings(context)
            },
            onIgnoreBattery = {
                if (!snapshot.batteryIgnored) {
                    onOpenExternalSettings()
                    openBatterySettings(context)
                }
            },
            onTogglePinGuard = { enable ->
                if (enable) {
                    BrightnessPrefs.setPinEnabled(context, true)
                    snapshot = readSnapshot(context)
                } else {
                    verifyDialogAction = {
                        BrightnessPrefs.setPinEnabled(context, false)
                        onUnlock()
                        snapshot = readSnapshot(context)
                    }
                    showVerifyDialog = true
                }
            },
            onChangePasswordClick = {
                verifyDialogAction = {
                    showChangePasswordDialog = true
                }
                showVerifyDialog = true
            },
            onResetStats = {
                BrightnessPrefs.resetClampStats(context)
                snapshot = readSnapshot(context)
            }
        )
    }

    if (showVerifyDialog) {
        PasswordDialog(
            title = "Masukkan Password",
            description = "Masukkan password admin untuk melanjutkan.",
            confirmText = "Konfirmasi",
            onDismiss = {
                showVerifyDialog = false
                verifyDialogAction = null
            },
            onSubmit = { input ->
                if (BrightnessPrefs.verifyPassword(context, input)) {
                    val action = verifyDialogAction
                    showVerifyDialog = false
                    verifyDialogAction = null
                    action?.invoke()
                    null
                } else {
                    "Password salah. Silakan coba lagi."
                }
            }
        )
    }

    if (showChangePasswordDialog) {
        PasswordDialog(
            title = "Ubah Password Aplikasi",
            description = "Masukkan password baru (4 sampai 8 digit angka).",
            confirmText = "Simpan",
            onDismiss = { showChangePasswordDialog = false },
            onSubmit = { newPwd ->
                if (newPwd.length in 4..8 && newPwd.all { it.isDigit() }) {
                    BrightnessPrefs.setPassword(context, newPwd)
                    Toast.makeText(context, "Password berhasil diperbarui.", Toast.LENGTH_SHORT).show()
                    showChangePasswordDialog = false
                    null
                } else {
                    "Password harus 4 sampai 8 digit angka."
                }
            }
        )
    }
}

@Composable
private fun LoginScreen(onAuthenticated: () -> Unit) {
    val context = LocalContext.current
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun submit() {
        if (BrightnessPrefs.verifyPassword(context, password.trim())) {
            errorMessage = null
            password = ""
            onAuthenticated()
        } else {
            errorMessage = "Password salah. Silakan coba lagi."
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgScreen)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(BrandPrimary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.BrightnessHigh,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Interlock Brightness",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Masukkan password untuk membuka pengaturan kecerahan POS.",
                    fontSize = 13.sp,
                    color = TextSecondary
                )

                Spacer(modifier = Modifier.height(20.dp))

                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        if (it.length <= 8 && it.all(Char::isDigit)) {
                            password = it
                            errorMessage = null
                        }
                    },
                    label = { Text("Password") },
                    singleLine = true,
                    isError = errorMessage != null,
                    supportingText = errorMessage?.let { msg -> { Text(msg) } },
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) {
                                    Icons.Default.VisibilityOff
                                } else {
                                    Icons.Default.Visibility
                                },
                                contentDescription = null
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.NumberPassword,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = { submit() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary)
                ) {
                    Text("Masuk", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Layanan pengunci kecerahan tetap aktif di latar belakang.",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
private fun DashboardScreen(
    snapshot: BrightnessUiSnapshot,
    pendingCapPercent: Int,
    onPendingCapChange: (Int) -> Unit,
    onLockApp: () -> Unit,
    onToggleLock: () -> Unit,
    onSafeBrightnessChange: (Int) -> Unit,
    onApplyCapNow: () -> Unit,
    onSaveCap: () -> Unit,
    onOpenDisplaySettings: () -> Unit,
    onGrantWritePermission: () -> Unit,
    onIgnoreBattery: () -> Unit,
    onTogglePinGuard: (Boolean) -> Unit,
    onChangePasswordClick: () -> Unit,
    onResetStats: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgScreen)
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(BrandPrimary)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.BrightnessHigh,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Interlock Brightness",
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Pengunci Kecerahan Layar untuk iMin D1 Pro & D1 Lite",
                    color = Color(0xFFD1FAE5),
                    fontSize = 12.sp
                )
            }

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = StatusActiveBadge
            ) {
                Text(
                    text = "MAX ${snapshot.maxPercent}%",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            if (snapshot.pinEnabled) {
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onLockApp,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    modifier = Modifier.height(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Kunci", fontSize = 12.sp)
                }
            }
        }

        // Scrollable Body (2-column on wide landscape POS tablets)
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWide = maxWidth >= 760.dp
            val scrollState = rememberScrollState()

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                StatusHeroCard(snapshot = snapshot, onToggleLock = onToggleLock)

                if (isWide) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            LiveBrightnessCard(
                                snapshot = snapshot,
                                onSafeBrightnessChange = onSafeBrightnessChange,
                                onApplyCapNow = onApplyCapNow,
                                onOpenDisplaySettings = onOpenDisplaySettings
                            )
                            MaxCapSetupCard(
                                pendingCapPercent = pendingCapPercent,
                                onPendingCapChange = onPendingCapChange,
                                onSaveCap = onSaveCap
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            PermissionsSecurityCard(
                                snapshot = snapshot,
                                onGrantWritePermission = onGrantWritePermission,
                                onIgnoreBattery = onIgnoreBattery,
                                onTogglePinGuard = onTogglePinGuard,
                                onChangePasswordClick = onChangePasswordClick
                            )
                            DeviceInfoCard(
                                snapshot = snapshot,
                                onResetStats = onResetStats
                            )
                        }
                    }
                } else {
                    LiveBrightnessCard(
                        snapshot = snapshot,
                        onSafeBrightnessChange = onSafeBrightnessChange,
                        onApplyCapNow = onApplyCapNow,
                        onOpenDisplaySettings = onOpenDisplaySettings
                    )
                    MaxCapSetupCard(
                        pendingCapPercent = pendingCapPercent,
                        onPendingCapChange = onPendingCapChange,
                        onSaveCap = onSaveCap
                    )
                    PermissionsSecurityCard(
                        snapshot = snapshot,
                        onGrantWritePermission = onGrantWritePermission,
                        onIgnoreBattery = onIgnoreBattery,
                        onTogglePinGuard = onTogglePinGuard,
                        onChangePasswordClick = onChangePasswordClick
                    )
                    DeviceInfoCard(
                        snapshot = snapshot,
                        onResetStats = onResetStats
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusHeroCard(snapshot: BrightnessUiSnapshot, onToggleLock: () -> Unit) {
    val bg: Color
    val border: Color
    val textColor: Color
    val buttonColor: Color
    val title: String
    val desc: String
    val buttonText: String

    when {
        !snapshot.canWrite -> {
            bg = StatusWarningBg
            border = StatusWarningBorder
            textColor = StatusWarningText
            buttonColor = StatusWarningBadge
            title = "Izin Sistem Diperlukan"
            desc = "Berikan izin \"Ubah Pengaturan Sistem\" agar aplikasi dapat menahan kecerahan maksimal ${snapshot.maxPercent}%."
            buttonText = "Beri Izin"
        }
        snapshot.lockEnabled -> {
            bg = StatusActiveBg
            border = StatusActiveBorder
            textColor = StatusActiveText
            buttonColor = StatusActiveBadge
            title = "Interlock Aktif"
            desc = "Kecerahan layar dikunci maksimal ${snapshot.maxPercent}% (${snapshot.maxRaw}/255). Kecerahan otomatis dinonaktifkan."
            buttonText = "Matikan Interlock"
        }
        else -> {
            bg = StatusPausedBg
            border = StatusPausedBorder
            textColor = StatusPausedText
            buttonColor = StatusPausedBadge
            title = "Interlock Nonaktif"
            desc = "Kecerahan layar tidak dibatasi. Aktifkan kembali untuk mengunci di maksimal ${snapshot.maxPercent}%."
            buttonText = "Aktifkan Interlock"
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = BorderStroke(1.5.dp, border)
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, color = textColor, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = desc, color = textColor, fontSize = 13.sp)
            }
            Spacer(modifier = Modifier.width(14.dp))
            Button(
                onClick = onToggleLock,
                colors = ButtonDefaults.buttonColors(containerColor = buttonColor),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.height(46.dp)
            ) {
                Text(buttonText, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun LiveBrightnessCard(
    snapshot: BrightnessUiSnapshot,
    onSafeBrightnessChange: (Int) -> Unit,
    onApplyCapNow: () -> Unit,
    onOpenDisplaySettings: () -> Unit
) {
    val barFraction = (snapshot.currentPercent / 100f).coerceIn(0f, 1f)
    val capFraction = (snapshot.maxPercent / 100f).coerceIn(0.1f, 1f)
    val barColor = if (snapshot.currentRaw > snapshot.maxRaw) CapMarkerRed else BrandAccent

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Kecerahan Saat Ini",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextSecondary
                    )
                    Text(
                        text = "${snapshot.currentPercent}%",
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Nilai sistem: ${snapshot.currentRaw} / 255",
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                    Text(
                        text = "Batas Maks: ${snapshot.maxPercent}% (${snapshot.maxRaw}/255)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = CapMarkerRed
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Visual brightness bar with dynamic red cap marker
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                val trackWidth = maxWidth
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFFE2E8F0))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(barFraction)
                            .clip(RoundedCornerShape(6.dp))
                            .background(barColor)
                    )
                }
                Box(
                    modifier = Modifier
                        .padding(start = (trackWidth * capFraction) - 1.5.dp)
                        .width(3.dp)
                        .height(22.dp)
                        .background(CapMarkerRed)
                )
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                Text("0%", fontSize = 11.sp, color = TextSecondary, modifier = Modifier.weight(1f))
                Text(
                    "Batas ${snapshot.maxPercent}% → 100%",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = CapMarkerRed
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = BorderSubtle)

            Text(
                text = "Atur Kecerahan Aman (10% - ${snapshot.maxPercent}%)",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Slider(
                value = snapshot.currentPercent.coerceIn(10, snapshot.maxPercent).toFloat(),
                onValueChange = { onSafeBrightnessChange(it.roundToInt()) },
                valueRange = 10f..snapshot.maxPercent.coerceAtLeast(11).toFloat(),
                enabled = snapshot.canWrite && snapshot.maxPercent > 10,
                colors = SliderDefaults.colors(
                    thumbColor = BrandPrimary,
                    activeTrackColor = BrandPrimary
                )
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onApplyCapNow,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Text("Terapkan ${snapshot.maxPercent}%", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onOpenDisplaySettings,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.weight(1f).height(46.dp)
                ) {
                    Text("Pengaturan Layar", fontSize = 13.sp, color = TextPrimary)
                }
            }
        }
    }
}

@Composable
private fun MaxCapSetupCard(
    pendingCapPercent: Int,
    onPendingCapChange: (Int) -> Unit,
    onSaveCap: () -> Unit
) {
    val rawPreview = if (pendingCapPercent >= 100) {
        255
    } else {
        floor((pendingCapPercent / 100.0) * 255.0).toInt()
    }
    val presets = listOf(50, 60, 70, 80, 100)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = "Setup Batas Maksimal Brightness",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Ubah standar batas maksimal kecerahan sesuai kebutuhan POS (default 70%).",
                fontSize = 12.sp,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Batas dipilih: $pendingCapPercent% ($rawPreview / 255)",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = BrandPrimary
            )
            Slider(
                value = pendingCapPercent.toFloat(),
                onValueChange = { onPendingCapChange(it.roundToInt()) },
                valueRange = 10f..100f,
                colors = SliderDefaults.colors(
                    thumbColor = CapMarkerRed,
                    activeTrackColor = CapMarkerRed
                )
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                presets.forEach { preset ->
                    val selected = pendingCapPercent == preset
                    OutlinedButton(
                        onClick = { onPendingCapChange(preset) },
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(
                            if (selected) 2.dp else 1.dp,
                            if (selected) BrandPrimary else BorderSubtle
                        ),
                        modifier = Modifier.weight(1f).height(38.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                    ) {
                        Text(
                            text = "$preset%",
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) BrandPrimary else TextPrimary
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onSaveCap,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary),
                modifier = Modifier.fillMaxWidth().height(46.dp)
            ) {
                Text("Simpan Batas Maksimal", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PermissionsSecurityCard(
    snapshot: BrightnessUiSnapshot,
    onGrantWritePermission: () -> Unit,
    onIgnoreBattery: () -> Unit,
    onTogglePinGuard: (Boolean) -> Unit,
    onChangePasswordClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = "Izin & Keamanan POS",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(12.dp))

            PermissionRow(
                title = "Ubah Pengaturan Sistem",
                subtitle = "Wajib untuk membatasi brightness Android 11",
                buttonText = if (snapshot.canWrite) "Aktif" else "Beri Izin",
                buttonColor = if (snapshot.canWrite) StatusActiveBadge else StatusWarningBadge,
                onClick = onGrantWritePermission
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = BorderSubtle)

            PermissionRow(
                title = "Optimasi Baterai",
                subtitle = "Mencegah layanan dimatikan sistem saat standby",
                buttonText = if (snapshot.batteryIgnored) "Aktif" else "Abaikan",
                buttonColor = if (snapshot.batteryIgnored) StatusActiveBadge else StatusWarningBadge,
                onClick = onIgnoreBattery
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = BorderSubtle)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Password Masuk Aplikasi",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Default: 1891 (bisa diubah kapan saja)",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                }
                OutlinedButton(
                    onClick = onChangePasswordClick,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.height(40.dp)
                ) {
                    Text("Ubah Password", fontSize = 12.sp, color = TextPrimary)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = snapshot.pinEnabled,
                    onCheckedChange = onTogglePinGuard
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    buttonText: String,
    buttonColor: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Text(text = subtitle, fontSize = 12.sp, color = TextSecondary)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(containerColor = buttonColor),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.height(40.dp)
        ) {
            Text(buttonText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DeviceInfoCard(
    snapshot: BrightnessUiSnapshot,
    onResetStats: () -> Unit
) {
    val timeFormat = remember { SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()) }
    val lastClampText = if (snapshot.lastClampTime > 0L && snapshot.lastClampFrom >= 0) {
        "${timeFormat.format(Date(snapshot.lastClampTime))} (dari ${BrightnessController.rawToPercent(snapshot.lastClampFrom)}%)"
    } else {
        "Belum ada"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Informasi Perangkat & Log",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onResetStats) {
                    Text("Reset", color = TextSecondary)
                }
            }
            InfoRow("Perangkat", BrightnessController.getDeviceLabel())
            InfoRow("Versi Android", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            InfoRow(
                "Status Layanan",
                if (snapshot.serviceRunning) "Berjalan" else "Berhenti",
                valueColor = if (snapshot.serviceRunning) StatusActiveText else TextSecondary
            )
            InfoRow(
                "Kecerahan Otomatis",
                if (snapshot.autoBrightness) "Aktif" else "Mati",
                valueColor = if (snapshot.autoBrightness) StatusWarningText else TextPrimary
            )
            InfoRow("Jumlah Penahanan (>${snapshot.maxPercent}%)", snapshot.clampCount.toString())
            InfoRow("Penahanan Terakhir", lastClampText)
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, valueColor: Color = TextPrimary) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, fontSize = 13.sp, color = TextSecondary)
        Text(text = value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = valueColor)
    }
}

@Composable
private fun PasswordDialog(
    title: String,
    description: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onSubmit: (String) -> String?
) {
    var input by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(description, fontSize = 13.sp, color = TextSecondary)
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        if (it.length <= 8 && it.all(Char::isDigit)) {
                            input = it
                            error = null
                        }
                    },
                    label = { Text("Password (4-8 digit)") },
                    singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { msg -> { Text(msg) } },
                    visualTransformation = if (visible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { visible = !visible }) {
                            Icon(
                                imageVector = if (visible) {
                                    Icons.Default.VisibilityOff
                                } else {
                                    Icons.Default.Visibility
                                },
                                contentDescription = null
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.NumberPassword,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = {
                        error = onSubmit(input.trim())
                    }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { error = onSubmit(input.trim()) },
                colors = ButtonDefaults.buttonColors(containerColor = BrandPrimary)
            ) {
                Text(confirmText)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

private fun openWriteSettings(context: android.content.Context) {
    val intent = Intent(
        Settings.ACTION_MANAGE_WRITE_SETTINGS,
        Uri.parse("package:${context.packageName}")
    )
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        context.startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}

@SuppressLint("BatteryLife")
private fun openBatterySettings(context: android.content.Context) {
    val intent = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${context.packageName}")
    )
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }
}
