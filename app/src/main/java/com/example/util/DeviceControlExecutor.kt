package com.example.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import com.example.service.UltronAccessibilityService
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlin.math.roundToInt

enum class DeviceActionType {
    NONE,
    FLASHLIGHT_ON,
    FLASHLIGHT_OFF,
    VOLUME_UP,
    VOLUME_DOWN,
    VOLUME_SET,
    VOLUME_MUTE,
    VOLUME_UNMUTE,
    MEDIA_PLAY_PAUSE,
    MEDIA_NEXT,
    MEDIA_PREVIOUS,
    OPEN_APP,
    OPEN_URL,
    WEB_SEARCH,
    YOUTUBE_SEARCH,
    MAPS_NAVIGATE,
    DIAL_NUMBER,
    COMPOSE_SMS,
    COMPOSE_WHATSAPP,
    SET_ALARM,
    SET_TIMER,
    OPEN_SETTINGS,
    TAKE_PHOTO,
    SYSTEM_HOME,
    SYSTEM_BACK,
    SYSTEM_RECENTS,
    SYSTEM_NOTIFICATIONS,
    SYSTEM_QUICK_SETTINGS,
    LOCK_SCREEN,
    TAKE_SCREENSHOT,
    SCROLL_DOWN,
    SCROLL_UP,
    TAP_TEXT,
    TYPE_TEXT,
    READ_SCREEN,
    OPEN_ACCESSIBILITY_SETTINGS;

    companion object {
        fun fromWireName(raw: String): DeviceActionType {
            val cleaned = raw.trim().uppercase().replace("-", "_").replace(" ", "_")
            return entries.firstOrNull { it.name == cleaned } ?: NONE
        }
    }
}

data class DeviceActionOutcome(
    val executed: Boolean,
    val messageOverride: String? = null,
    val screenSummary: String? = null,
    val requiresAccessibility: Boolean = false
)

class DeviceControlExecutor(private val context: Context) {

    fun execute(
        actionType: DeviceActionType,
        targetValue: String = "",
        secondaryValue: String = ""
    ): DeviceActionOutcome {
        return when (actionType) {
            DeviceActionType.NONE -> DeviceActionOutcome(executed = false)
            DeviceActionType.FLASHLIGHT_ON -> setTorch(true)
            DeviceActionType.FLASHLIGHT_OFF -> setTorch(false)
            DeviceActionType.VOLUME_UP -> adjustVolume(AudioManager.ADJUST_RAISE)
            DeviceActionType.VOLUME_DOWN -> adjustVolume(AudioManager.ADJUST_LOWER)
            DeviceActionType.VOLUME_MUTE -> muteOrUnmute(mute = true)
            DeviceActionType.VOLUME_UNMUTE -> muteOrUnmute(mute = false)
            DeviceActionType.VOLUME_SET -> setVolumePercent(targetValue)
            DeviceActionType.MEDIA_PLAY_PAUSE -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            DeviceActionType.MEDIA_NEXT -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
            DeviceActionType.MEDIA_PREVIOUS -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            DeviceActionType.OPEN_APP -> openInstalledApp(targetValue)
            DeviceActionType.OPEN_URL -> openUrl(targetValue)
            DeviceActionType.WEB_SEARCH -> openUrl(
                "https://www.google.com/search?q=${encode(targetValue)}"
            )
            DeviceActionType.YOUTUBE_SEARCH -> openUrl(
                "https://www.youtube.com/results?search_query=${encode(targetValue)}"
            )
            DeviceActionType.MAPS_NAVIGATE -> openMaps(targetValue)
            DeviceActionType.DIAL_NUMBER -> dialNumber(targetValue)
            DeviceActionType.COMPOSE_SMS -> composeSms(targetValue, secondaryValue)
            DeviceActionType.COMPOSE_WHATSAPP -> composeWhatsApp(targetValue, secondaryValue)
            DeviceActionType.SET_ALARM -> setAlarm(targetValue, secondaryValue)
            DeviceActionType.SET_TIMER -> setTimer(targetValue, secondaryValue)
            DeviceActionType.OPEN_SETTINGS -> openSettingsTarget(targetValue)
            DeviceActionType.TAKE_PHOTO -> launchActivity(Intent(MediaStore.ACTION_IMAGE_CAPTURE))
            DeviceActionType.SYSTEM_HOME -> runAccessibilityAction { it.performHome() }
            DeviceActionType.SYSTEM_BACK -> runAccessibilityAction { it.performBack() }
            DeviceActionType.SYSTEM_RECENTS -> runAccessibilityAction { it.performRecents() }
            DeviceActionType.SYSTEM_NOTIFICATIONS -> runAccessibilityAction { it.openNotifications() }
            DeviceActionType.SYSTEM_QUICK_SETTINGS -> runAccessibilityAction { it.openQuickSettings() }
            DeviceActionType.LOCK_SCREEN -> runAccessibilityAction { it.lockScreen() }
            DeviceActionType.TAKE_SCREENSHOT -> runAccessibilityAction { it.takeScreenshotAction() }
            DeviceActionType.SCROLL_DOWN -> runAccessibilityAction { it.scrollScreen(down = true) }
            DeviceActionType.SCROLL_UP -> runAccessibilityAction { it.scrollScreen(down = false) }
            DeviceActionType.TAP_TEXT -> runAccessibilityAction { it.tapByText(targetValue) }
            DeviceActionType.TYPE_TEXT -> runAccessibilityAction { it.typeTextIntoFocused(targetValue) }
            DeviceActionType.READ_SCREEN -> {
                val acc = UltronAccessibilityService.instance
                if (acc == null) {
                    openAccessibilitySettings()
                    DeviceActionOutcome(
                        executed = false,
                        requiresAccessibility = true,
                        messageOverride = "Screen access ke liye Ultron AI Mobile Control ko Accessibility Settings mein enable karein — settings khol di gayi hain."
                    )
                } else {
                    val summary = acc.readScreenSummary()
                    DeviceActionOutcome(
                        executed = true,
                        screenSummary = summary.ifBlank { "Screen par koi readable text nazar nahi aaya." }
                    )
                }
            }
            DeviceActionType.OPEN_ACCESSIBILITY_SETTINGS -> {
                openAccessibilitySettings()
                DeviceActionOutcome(executed = true)
            }
        }
    }

    fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        launchActivity(intent)
    }

    private fun setTorch(enable: Boolean): DeviceActionOutcome {
        return runCatching {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return DeviceActionOutcome(
                executed = false,
                messageOverride = "Is device par flashlight hardware available nahi hai."
            )
            cm.setTorchMode(cameraId, enable)
            DeviceActionOutcome(executed = true)
        }.getOrElse { err ->
            DeviceActionOutcome(
                executed = false,
                messageOverride = "Flashlight control failed: ${err.localizedMessage ?: "camera busy"}"
            )
        }
    }

    private fun adjustVolume(direction: Int): DeviceActionOutcome {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        return DeviceActionOutcome(executed = true)
    }

    private fun muteOrUnmute(mute: Boolean): DeviceActionOutcome {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val direction = if (mute) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        return DeviceActionOutcome(executed = true)
    }

    private fun setVolumePercent(raw: String): DeviceActionOutcome {
        val percent = Regex("\\d+").find(raw)?.value?.toIntOrNull()?.coerceIn(0, 100)
            ?: return DeviceActionOutcome(executed = false)
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = ((percent / 100f) * max).roundToInt().coerceIn(0, max)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
        return DeviceActionOutcome(executed = true)
    }

    private fun sendMediaKey(keyCode: Int): DeviceActionOutcome {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        return DeviceActionOutcome(executed = true)
    }

    private fun openInstalledApp(rawName: String): DeviceActionOutcome {
        val query = rawName.trim()
        if (query.isEmpty()) {
            return DeviceActionOutcome(executed = false, messageOverride = "App ka naam batayein.")
        }
        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcherIntent, 0)
        }

        val normQuery = query.lowercase()
        val match = resolved.firstOrNull {
            it.loadLabel(pm).toString().equals(query, ignoreCase = true)
        } ?: resolved.firstOrNull {
            it.loadLabel(pm).toString().lowercase().startsWith(normQuery)
        } ?: resolved.firstOrNull {
            it.loadLabel(pm).toString().lowercase().contains(normQuery)
        }

        if (match == null) {
            return DeviceActionOutcome(
                executed = false,
                messageOverride = "'$query' app is device par installed nahi mila."
            )
        }

        val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName)
            ?: return DeviceActionOutcome(
                executed = false,
                messageOverride = "'$query' ko launch nahi kiya ja saka."
            )
        return launchActivity(launch)
    }

    private fun openUrl(rawUrl: String): DeviceActionOutcome {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return DeviceActionOutcome(executed = false)
        val normalized = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
        return launchActivity(Intent(Intent.ACTION_VIEW, Uri.parse(normalized)))
    }

    private fun openMaps(query: String): DeviceActionOutcome {
        val uri = Uri.parse("geo:0,0?q=${encode(query.ifBlank { "current location" })}")
        return launchActivity(Intent(Intent.ACTION_VIEW, uri))
    }

    private fun dialNumber(rawNumber: String): DeviceActionOutcome {
        val digits = rawNumber.replace(Regex("[^0-9+*#]"), "")
        if (digits.isEmpty()) {
            return openInstalledApp("Phone")
        }
        return launchActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits")))
    }

    private fun composeSms(phoneOrName: String, message: String): DeviceActionOutcome {
        val digits = phoneOrName.replace(Regex("[^0-9+]"), "")
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$digits")).apply {
            if (message.isNotBlank()) putExtra("sms_body", message)
        }
        return launchActivity(intent)
    }

    private fun composeWhatsApp(phoneOrQuery: String, message: String): DeviceActionOutcome {
        val digits = phoneOrQuery.replace(Regex("[^0-9]"), "")
        val uri = if (digits.isNotEmpty()) {
            val msgParam = if (message.isNotBlank()) "?text=${encode(message)}" else ""
            Uri.parse("https://wa.me/$digits$msgParam")
        } else if (message.isNotBlank()) {
            Uri.parse("https://api.whatsapp.com/send?text=${encode(message)}")
        } else {
            return openInstalledApp("WhatsApp")
        }
        return launchActivity(Intent(Intent.ACTION_VIEW, uri))
    }

    private fun setAlarm(timeRaw: String, label: String): DeviceActionOutcome {
        val nums = Regex("\\d+").findAll(timeRaw).map { it.value.toInt() }.toList()
        if (nums.isEmpty()) {
            return launchActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS))
        }
        var hour = nums[0].coerceIn(0, 23)
        val minute = nums.getOrNull(1)?.coerceIn(0, 59) ?: 0
        val lower = timeRaw.lowercase()
        if ("pm" in lower && hour in 1..11) hour += 12
        if ("am" in lower && hour == 12) hour = 0

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            if (label.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
        }
        return launchActivity(intent)
    }

    private fun setTimer(durationRaw: String, label: String): DeviceActionOutcome {
        val number = Regex("\\d+").find(durationRaw)?.value?.toIntOrNull()
            ?: return launchActivity(Intent(AlarmClock.ACTION_SHOW_TIMERS))
        val lower = durationRaw.lowercase()
        val seconds = when {
            "hour" in lower || "ghant" in lower || "hr" in lower -> number * 3600
            "sec" in lower -> number
            else -> number * 60
        }.coerceAtLeast(1)

        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            if (label.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
        }
        return launchActivity(intent)
    }

    private fun openSettingsTarget(target: String): DeviceActionOutcome {
        val lower = target.lowercase()
        val action = when {
            "wifi" in lower || "wi-fi" in lower -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Settings.Panel.ACTION_WIFI
                } else {
                    Settings.ACTION_WIFI_SETTINGS
                }
            }
            "internet" in lower || "mobile data" in lower || "data" in lower -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Settings.Panel.ACTION_INTERNET_CONNECTIVITY
                } else {
                    Settings.ACTION_WIRELESS_SETTINGS
                }
            }
            "bluetooth" in lower -> Settings.ACTION_BLUETOOTH_SETTINGS
            "volume" in lower || "sound" in lower -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Settings.Panel.ACTION_VOLUME
                } else {
                    Settings.ACTION_SOUND_SETTINGS
                }
            }
            "display" in lower || "bright" in lower -> Settings.ACTION_DISPLAY_SETTINGS
            "battery" in lower -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "location" in lower || "gps" in lower -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "accessibility" in lower -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            "airplane" in lower || "flight" in lower -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            "app" in lower -> Settings.ACTION_APPLICATION_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        return launchActivity(Intent(action))
    }

    private fun runAccessibilityAction(
        block: (UltronAccessibilityService) -> Boolean
    ): DeviceActionOutcome {
        val acc = UltronAccessibilityService.instance
        if (acc == null) {
            openAccessibilitySettings()
            return DeviceActionOutcome(
                executed = false,
                requiresAccessibility = true,
                messageOverride = "Full mobile control (screen lock, back, home, scroll, tap) ke liye Accessibility Settings mein 'Ultron AI Mobile Control' ON karein."
            )
        }
        val ok = block(acc)
        return DeviceActionOutcome(
            executed = ok,
            messageOverride = if (!ok) "Yeh screen action abhi perform nahi ho saka." else null
        )
    }

    private fun launchActivity(intent: Intent): DeviceActionOutcome {
        val acc = UltronAccessibilityService.instance
        if (acc != null && acc.launchActivitySafely(intent)) {
            return DeviceActionOutcome(executed = true)
        }
        return runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            DeviceActionOutcome(executed = true)
        }.getOrElse { err ->
            DeviceActionOutcome(
                executed = false,
                messageOverride = "Action launch nahi ho saka: ${err.localizedMessage ?: "unknown error"}"
            )
        }
    }

    private fun encode(text: String): String =
        URLEncoder.encode(text, StandardCharsets.UTF_8.toString())
}
