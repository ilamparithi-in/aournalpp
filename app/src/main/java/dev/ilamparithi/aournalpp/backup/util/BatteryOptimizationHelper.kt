package dev.ilamparithi.aournalpp.backup.util

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log

/**
 * Helper to check and request Unrestricted Battery Optimization exemption,
 * and provide device-specific manufacturer guidance via dontkillmyapp.com.
 *
 * Android (especially OEM skins such as Samsung One UI, Xiaomi MIUI, Huawei EMUI) aggressively
 * terminates background jobs and blocks socket DNS/network access (`resolv: network access blocked for uid`)
 * when an app is in the background unless battery optimization is set to "Unrestricted"
 * (i.e. power-save whitelist / `isIgnoringBatteryOptimizations`).
 */
object BatteryOptimizationHelper {
    private const val TAG = "BatteryOptimization"

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        return powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: false
    }

    @SuppressLint("BatteryLife")
    fun requestIgnoreBatteryOptimization(context: Context) {
        val packageName = context.packageName
        try {
            // Directly displays the system prompt dialog:
            // "Let app always run in background? Allowing <App> to always run in background may use more battery."
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Direct ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS failed, trying settings list", e)
            try {
                val fallbackIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallbackIntent)
            } catch (fallbackEx: Exception) {
                Log.e(TAG, "Fallback to ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS failed", fallbackEx)
                try {
                    val appDetailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:$packageName")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(appDetailsIntent)
                } catch (detailsEx: Exception) {
                    Log.e(TAG, "Failed to launch application details settings", detailsEx)
                }
            }
        }
    }

    /**
     * Resolves the OEM manufacturer name to its dedicated guide URL on dontkillmyapp.com.
     * Pure function for deterministic testing (ADR 0018).
     */
    fun resolveDontKillMyAppUrl(manufacturer: String): String {
        val clean = manufacturer.lowercase().trim()
        val knownOems = setOf(
            "samsung", "xiaomi", "huawei", "oneplus", "oppo",
            "vivo", "realme", "motorola", "nokia", "sony",
            "asus", "meizu", "unihertz", "lenovo", "google", "honor"
        )
        return if (clean in knownOems) {
            "https://dontkillmyapp.com/$clean"
        } else {
            "https://dontkillmyapp.com"
        }
    }

    /**
     * Opens the device manufacturer guide on dontkillmyapp.com to guide users on OEM-specific
     * "Sleeping Apps" or aggressive task killing settings.
     */
    fun openDontKillMyApp(context: Context) {
        val url = resolveDontKillMyAppUrl(Build.MANUFACTURER)
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open dontkillmyapp URL: $url", e)
        }
    }
}
