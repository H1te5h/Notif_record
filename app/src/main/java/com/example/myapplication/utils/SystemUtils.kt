package com.example.myapplication.utils

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import com.example.myapplication.R

object SystemUtils {

    fun isNotificationListenerEnabled(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    fun requestNotificationAccessPermission(activity: Activity) {
        try {
            activity.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            Toast.makeText(
                activity,
                "Please find '${activity.getString(R.string.app_name)}' and grant Notification Access.",
                Toast.LENGTH_LONG
            ).show()
        } catch (e: Exception) {
            Toast.makeText(
                activity,
                "Could not open Notification Access settings. Please find it manually in system settings.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun requestDisableBatteryOptimization(activity: Activity) {
        val pm = activity.getSystemService(PowerManager::class.java)
        if (pm == null) {
            Toast.makeText(activity, "Could not access PowerManager.", Toast.LENGTH_SHORT).show()
            return
        }
        if (pm.isIgnoringBatteryOptimizations(activity.packageName)) {
            Toast.makeText(activity, "Battery optimization is already disabled for this app.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            activity.startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData("package:${activity.packageName}".toUri())
            )
        } catch (e: Exception) {
            // Some phones block the direct dialog: fall back to the general battery list.
            try {
                activity.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                Toast.makeText(activity, "Find this app and choose 'Don't optimize'.", Toast.LENGTH_LONG).show()
            } catch (e2: Exception) {
                Toast.makeText(activity, "Please adjust battery settings manually.", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun isBatteryOptimizationDisabled(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) ?: false
}