package com.example.device

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.URLEncoder

data class InstalledAppInfo(
    val label: String,
    val packageName: String
)

data class DeviceTelemetry(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val freeStorageGb: Double,
    val totalStorageGb: Double,
    val dndPolicyGranted: Boolean,
    val flashlightOn: Boolean
)

data class DeviceActionResult(
    val success: Boolean,
    val message: String,
    val badge: String = ""
)

class DeviceControlModule(private val context: Context) {
    private val appContext = context.applicationContext

    private val _flashlightOn = MutableStateFlow(false)
    val flashlightOn: StateFlow<Boolean> = _flashlightOn.asStateFlow()

    fun getTelemetry(): DeviceTelemetry {
        val batteryManager = appContext.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val batteryPct = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            .coerceIn(0, 100)
        val status = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_STATUS)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val stat = StatFs(Environment.getDataDirectory().path)
        val bytesPerGb = 1024.0 * 1024.0 * 1024.0
        val freeGb = (stat.availableBlocksLong * stat.blockSizeLong) / bytesPerGb
        val totalGb = (stat.blockCountLong * stat.blockSizeLong) / bytesPerGb

        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val dndGranted = nm.isNotificationPolicyAccessGranted

        return DeviceTelemetry(
            batteryPercent = batteryPct,
            isCharging = isCharging,
            freeStorageGb = freeGb,
            totalStorageGb = totalGb,
            dndPolicyGranted = dndGranted,
            flashlightOn = _flashlightOn.value
        )
    }

    fun getInstalledApps(): List<InstalledAppInfo> {
        val pm = appContext.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }
        return resolveInfos
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
                if (label.isEmpty()) null else InstalledAppInfo(label = label, packageName = pkg)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    fun launchAppByName(query: String): DeviceActionResult {
        val clean = query.trim().lowercase()
        if (clean.isEmpty()) {
            return DeviceActionResult(false, "Please tell me which app to open.")
        }
        if (clean.contains("camera")) {
            return openCamera()
        }
        if (clean.contains("settings")) {
            return openSystemSetting("settings")
        }

        val apps = getInstalledApps()
        val match = apps.firstOrNull { it.label.lowercase() == clean }
            ?: apps.firstOrNull { it.label.lowercase().contains(clean) }
            ?: apps.firstOrNull { it.packageName.lowercase().contains(clean.replace(" ", "")) }

        if (match == null) {
            return DeviceActionResult(
                success = false,
                message = "I couldn't find an installed app matching \"$query\" on this device."
            )
        }

        return launchPackage(match.packageName, match.label)
    }

    fun launchPackage(packageName: String, displayName: String = packageName): DeviceActionResult {
        val launchIntent = appContext.packageManager.getLaunchIntentForPackage(packageName)
            ?: return DeviceActionResult(false, "$displayName cannot be launched directly.")
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return startIntentSafely(launchIntent, "Opened $displayName", "App: $displayName")
    }

    fun openAppSettings(packageName: String = appContext.packageName): DeviceActionResult {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(intent, "Opened application settings.", "App Settings")
    }

    fun openSystemSetting(settingKey: String): DeviceActionResult {
        val normalized = settingKey.trim().lowercase()
        val (intent, label) = when {
            normalized.contains("wifi") || normalized.contains("wi-fi") -> {
                val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Settings.Panel.ACTION_WIFI
                } else {
                    Settings.ACTION_WIFI_SETTINGS
                }
                Intent(action) to "Wi-Fi settings"
            }
            normalized.contains("bluetooth") ->
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS) to "Bluetooth settings"
            normalized.contains("sound") || normalized.contains("volume") -> {
                val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Settings.Panel.ACTION_VOLUME
                } else {
                    Settings.ACTION_SOUND_SETTINGS
                }
                Intent(action) to "Sound & volume settings"
            }
            normalized.contains("display") || normalized.contains("brightness") ->
                Intent(Settings.ACTION_DISPLAY_SETTINGS) to "Display settings"
            normalized.contains("battery") ->
                Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS) to "Battery settings"
            normalized.contains("storage") ->
                Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS) to "Storage settings"
            normalized.contains("network") || normalized.contains("mobile") || normalized.contains("sim") ->
                Intent(Settings.ACTION_WIRELESS_SETTINGS) to "Mobile network settings"
            normalized.contains("location") || normalized.contains("gps") ->
                Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS) to "Location settings"
            normalized.contains("dnd") || normalized.contains("do not disturb") || normalized.contains("quiet") ->
                Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) to "Do Not Disturb access settings"
            normalized.contains("notification") ->
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) to "Notification access settings"
            else ->
                Intent(Settings.ACTION_SETTINGS) to "Device settings"
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return startIntentSafely(intent, "Opened $label.", label)
    }

    fun setFlashlight(enable: Boolean): DeviceActionResult {
        return try {
            val cameraManager = appContext.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            if (cameraId == null) {
                return DeviceActionResult(
                    success = false,
                    message = "No hardware camera flash was detected on this device."
                )
            }
            cameraManager.setTorchMode(cameraId, enable)
            _flashlightOn.value = enable
            DeviceActionResult(
                success = true,
                message = if (enable) "Flashlight turned on." else "Flashlight turned off.",
                badge = if (enable) "Flashlight ON" else "Flashlight OFF"
            )
        } catch (e: Exception) {
            DeviceActionResult(
                success = false,
                message = "Unable to toggle flashlight: ${e.localizedMessage ?: "hardware unavailable"}."
            )
        }
    }

    fun openCamera(): DeviceActionResult {
        val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(intent, "Opened the camera.", "Camera")
    }

    fun setAlarm(hour: Int, minute: Int, label: String = "Sam Alarm"): DeviceActionResult {
        val h = hour.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, h)
            putExtra(AlarmClock.EXTRA_MINUTES, m)
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Sam Alarm" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val formatted = String.format("%02d:%02d", h, m)
        return startIntentSafely(intent, "Alarm ready for $formatted ($label).", "Alarm $formatted")
    }

    fun setSystemTimer(seconds: Int, label: String = "Sam Timer"): DeviceActionResult {
        val safeSec = seconds.coerceIn(1, 86400)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, safeSec)
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Sam Timer" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val mins = safeSec / 60
        val remSec = safeSec % 60
        val labelTime = if (mins > 0 && remSec == 0) "${mins}m" else if (mins > 0) "${mins}m ${remSec}s" else "${remSec}s"
        return startIntentSafely(intent, "Timer configured for $labelTime.", "Timer $labelTime")
    }

    fun controlMedia(command: String): DeviceActionResult {
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val normalized = command.trim().lowercase()
        return when {
            normalized.contains("volume up") || normalized.contains("louder") -> {
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_RAISE,
                    AudioManager.FLAG_SHOW_UI
                )
                DeviceActionResult(true, "Increased media volume.", "Volume +")
            }
            normalized.contains("volume down") || normalized.contains("quieter") -> {
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_LOWER,
                    AudioManager.FLAG_SHOW_UI
                )
                DeviceActionResult(true, "Decreased media volume.", "Volume -")
            }
            normalized.contains("mute") -> {
                audioManager.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_MUTE,
                    AudioManager.FLAG_SHOW_UI
                )
                DeviceActionResult(true, "Muted media audio.", "Muted")
            }
            normalized.contains("next") || normalized.contains("skip") -> {
                dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_NEXT)
                DeviceActionResult(true, "Skipped to next track.", "Media Next")
            }
            normalized.contains("prev") || normalized.contains("back") -> {
                dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                DeviceActionResult(true, "Returned to previous track.", "Media Prev")
            }
            normalized.contains("pause") || normalized.contains("stop") -> {
                dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_PAUSE)
                DeviceActionResult(true, "Paused media playback.", "Media Paused")
            }
            else -> {
                dispatchMediaKey(audioManager, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                DeviceActionResult(true, "Toggled media playback.", "Play / Pause")
            }
        }
    }

    private fun dispatchMediaKey(audioManager: AudioManager, keyCode: Int) {
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audioManager.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    // --- COMMUNICATION (Always invoked after explicit user confirmation dialog) ---

    fun openDialer(phoneNumber: String): DeviceActionResult {
        val sanitized = phoneNumber.replace(Regex("[^0-9+*#]"), "")
        val intent = Intent(Intent.ACTION_DIAL).apply {
            data = Uri.parse("tel:$sanitized")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(
            intent,
            "Opened phone dialer for ${phoneNumber.ifBlank { "contacts" }}.",
            "Dialer"
        )
    }

    fun openContacts(): DeviceActionResult {
        val intent = Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(intent, "Opened Contacts.", "Contacts")
    }

    fun composeSms(recipient: String, message: String): DeviceActionResult {
        val sanitized = recipient.replace(Regex("[^0-9+]"), "")
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:$sanitized")
            putExtra("sms_body", message)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(intent, "Opened SMS composer with your draft.", "SMS Draft")
    }

    fun openWhatsAppMessage(phoneOrName: String, message: String): DeviceActionResult {
        val digits = phoneOrName.replace(Regex("[^0-9]"), "")
        val encodedText = URLEncoder.encode(message, "UTF-8")
        val uri = if (digits.length >= 7) {
            Uri.parse("https://wa.me/$digits?text=$encodedText")
        } else {
            Uri.parse("https://api.whatsapp.com/send?text=$encodedText")
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(intent, "Prepared WhatsApp message.", "WhatsApp")
    }

    fun composeEmail(recipient: String, subject: String, body: String): DeviceActionResult {
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:")
            if (recipient.isNotBlank()) {
                putExtra(Intent.EXTRA_EMAIL, arrayOf(recipient.trim()))
            }
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(intent, "Opened email composer.", "Email Draft")
    }

    fun shareText(text: String, title: String = "Share via Sam"): DeviceActionResult {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(sendIntent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(chooser, "Opened share sheet.", "Shared")
    }

    // --- CALENDAR, NAVIGATION, WEB & SMART HOME APPS ---

    fun openCalendar(eventTitle: String = ""): DeviceActionResult {
        val intent = if (eventTitle.isNotBlank()) {
            Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, eventTitle)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            val builder = CalendarContract.CONTENT_URI.buildUpon().appendPath("time")
            Intent(Intent.ACTION_VIEW, builder.build()).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return startIntentSafely(
            intent,
            if (eventTitle.isNotBlank()) "Prepared calendar event: $eventTitle" else "Opened Calendar.",
            "Calendar"
        )
    }

    fun openNavigation(destination: String): DeviceActionResult {
        val encoded = URLEncoder.encode(destination.ifBlank { "nearby" }, "UTF-8")
        val uri = if (destination.isNotBlank()) {
            Uri.parse("google.navigation:q=$encoded")
        } else {
            Uri.parse("geo:0,0?q=")
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val result = startIntentSafely(intent, "Launched navigation to $destination.", "Maps")
        if (!result.success) {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.google.com/maps/search/?api=1&query=$encoded")
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            return startIntentSafely(webIntent, "Opened Maps in browser for $destination.", "Maps Web")
        }
        return result
    }

    fun openUrl(url: String): DeviceActionResult {
        val trimmed = url.trim()
        val safeUrl = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(intent, "Opened $safeUrl.", "Web")
    }

    fun openSmartHomeApp(): DeviceActionResult {
        val candidates = listOf(
            "com.google.android.apps.chromecast.app" to "Google Home",
            "com.samsung.android.oneconnect" to "SmartThings"
        )
        for ((pkg, label) in candidates) {
            val intent = appContext.packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return startIntentSafely(intent, "Opened $label.", label)
            }
        }
        return openSystemSetting("settings")
    }

    fun openDefaultAssistantSettings(): DeviceActionResult {
        val intent = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(
            intent,
            "Opened Default Digital Assistant settings — select Sam to summon from any screen.",
            "Assistant Settings"
        )
    }

    fun openBatteryOptimizationSettings(): DeviceActionResult {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startIntentSafely(
            intent,
            "Opened Battery Optimization settings — set Sam to Unrestricted for reliable lock-screen listening.",
            "Battery Settings"
        )
    }

    fun isDeviceLocked(): Boolean {
        val km = appContext.getSystemService(Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager
        return km?.isKeyguardLocked == true
    }

    private fun startIntentSafely(
        intent: Intent,
        successMessage: String,
        badge: String
    ): DeviceActionResult {
        return try {
            appContext.startActivity(intent)
            DeviceActionResult(success = true, message = successMessage, badge = badge)
        } catch (e: Exception) {
            DeviceActionResult(
                success = false,
                message = "No supported app found on this device to handle this action (${e.localizedMessage ?: "unavailable"})."
            )
        }
    }
}
