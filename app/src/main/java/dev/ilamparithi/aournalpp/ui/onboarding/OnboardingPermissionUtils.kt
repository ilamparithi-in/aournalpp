package dev.ilamparithi.aournalpp.ui.onboarding

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import dev.ilamparithi.aournalpp.runtime.LinuxEnvironment
import java.io.File

const val ANDROID_STORAGE_LIMITATIONS_WIKI_URL =
    "https://github.com/ilamparithi-in/aournalpp/wiki/Android-Storage-Permissions"

enum class PermissionRequestAction {
    ALLOW,
    REQUEST_RUNTIME,
    OPEN_APP_SETTINGS
}

fun decideNotificationPermissionAction(
    hasPermission: Boolean,
    wasRequestedBefore: Boolean,
    shouldShowRationale: Boolean
): PermissionRequestAction = when {
    hasPermission -> PermissionRequestAction.ALLOW
    !wasRequestedBefore || shouldShowRationale -> PermissionRequestAction.REQUEST_RUNTIME
    else -> PermissionRequestAction.OPEN_APP_SETTINGS
}

fun checkStoragePermissionGranted(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        val read = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
        val write = ContextCompat.checkSelfPermission(
            context, Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
        read && write
    }
}

/**
 * Returns `true` when the app can access [dir] — either because [dir] is inside app-private
 * storage (exempt from scoped storage restrictions) or because shared storage permission is granted.
 */
fun hasStorageAccessForPath(
    context: Context,
    dir: File,
    env: LinuxEnvironment = LinuxEnvironment(context)
): Boolean {
    if (!env.requiresStoragePermission(dir)) return true
    return checkStoragePermissionGranted(context)
}

/**
 * Returns `true` when the app can access its configured Notes Home folder and any explicitly
 * configured special directories (audio, imported, emergency).
 */
fun hasActiveStorageAccess(
    context: Context,
    env: LinuxEnvironment = LinuxEnvironment(context)
): Boolean {
    val notesDir = env.getNotesDirectory()
    if (!hasStorageAccessForPath(context, notesDir, env)) return false

    val prefs = dev.ilamparithi.aournalpp.runtime.AppPreferences.getGeneralPrefs(context)
    val customSpecialKeys = listOf(
        LinuxEnvironment.PREF_KEY_AUDIO_DIR,
        LinuxEnvironment.PREF_KEY_IMPORTED_DIR,
        LinuxEnvironment.PREF_KEY_EMERGENCY_DIR
    )
    for (key in customSpecialKeys) {
        val customPath = prefs.getString(key, null)
        if (!customPath.isNullOrBlank()) {
            if (!hasStorageAccessForPath(context, File(customPath), env)) {
                return false
            }
        }
    }
    return true
}

fun launchStoragePermissionSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        try {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            val fallback = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
            context.startActivity(fallback)
        }
    } else {
        launchAppSettings(context)
    }
}

fun launchAppSettings(context: Context) {
    try {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        context.startActivity(intent)
    } catch (_: Exception) {}
}

fun checkNotificationPermissionGranted(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

fun checkMicPermissionGranted(context: Context): Boolean {
    return ContextCompat.checkSelfPermission(
        context, Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun launchNotificationSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        try {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            launchAppSettings(context)
        }
    } else {
        launchAppSettings(context)
    }
}
