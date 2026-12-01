package dev.kalle.calendars

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.time.LocalDate
import java.time.ZoneId

/**
 * The launcher icon shows today's date over its month's scene (design/icon-final). A launcher icon is a static
 * resource, so every date has its own activity-alias and exactly one is enabled. The app installs with the
 * neutral `.Launcher` entry; the first switch replaces it with today's.
 */
object LauncherIcon {
    private const val DAY_CHANGED = "dev.kalle.calendars.action.DAY_CHANGED"

    fun alias(context: Context, date: LocalDate): ComponentName {
        val mm = date.monthValue.toString().padStart(2, '0')
        val dd = date.dayOfMonth.toString().padStart(2, '0')
        return ComponentName(context.packageName, "dev.kalle.calendars.Today$mm$dd")
    }

    /** Enables today's entry, then disables every other one, and books the next midnight. */
    fun sync(context: Context) {
        val pm = context.packageManager
        val today = alias(context, LocalDate.now())
        runCatching {
            if (pm.getComponentEnabledSetting(today) != PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
                pm.setComponentEnabledSetting(today, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            // The new entry exists before the old one goes, so launchers can move a home-screen shortcut across.
            val launchers = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName)
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launchers, 0)
                .map { ComponentName(it.activityInfo.packageName, it.activityInfo.name) }
                .filter { it != today }
                .forEach { pm.setComponentEnabledSetting(it, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP) }
        }
        schedule(context)
    }

    /** A few minutes' delay is fine for an icon, so no exact-alarm permission is requested. */
    fun schedule(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val midnight = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() + 1_000
        val intent = PendingIntent.getBroadcast(context, 0, Intent(context, DayReceiver::class.java).setAction(DAY_CHANGED),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        runCatching {
            if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, midnight, intent)
            else alarms.setWindow(AlarmManager.RTC_WAKEUP, midnight, 10 * 60_000L, intent)
        }
    }
}

class DayReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = LauncherIcon.sync(context)
}

/** The same layers as the launcher icon, for the in-app Today control. */
val MonthScenes = intArrayOf(
    R.drawable.ic_cal_bg_01, R.drawable.ic_cal_bg_02, R.drawable.ic_cal_bg_03, R.drawable.ic_cal_bg_04,
    R.drawable.ic_cal_bg_05, R.drawable.ic_cal_bg_06, R.drawable.ic_cal_bg_07, R.drawable.ic_cal_bg_08,
    R.drawable.ic_cal_bg_09, R.drawable.ic_cal_bg_10, R.drawable.ic_cal_bg_11, R.drawable.ic_cal_bg_12)
val DateNumerals = intArrayOf(
    R.drawable.ic_cal_date_01, R.drawable.ic_cal_date_02, R.drawable.ic_cal_date_03, R.drawable.ic_cal_date_04,
    R.drawable.ic_cal_date_05, R.drawable.ic_cal_date_06, R.drawable.ic_cal_date_07, R.drawable.ic_cal_date_08,
    R.drawable.ic_cal_date_09, R.drawable.ic_cal_date_10, R.drawable.ic_cal_date_11, R.drawable.ic_cal_date_12,
    R.drawable.ic_cal_date_13, R.drawable.ic_cal_date_14, R.drawable.ic_cal_date_15, R.drawable.ic_cal_date_16,
    R.drawable.ic_cal_date_17, R.drawable.ic_cal_date_18, R.drawable.ic_cal_date_19, R.drawable.ic_cal_date_20,
    R.drawable.ic_cal_date_21, R.drawable.ic_cal_date_22, R.drawable.ic_cal_date_23, R.drawable.ic_cal_date_24,
    R.drawable.ic_cal_date_25, R.drawable.ic_cal_date_26, R.drawable.ic_cal_date_27, R.drawable.ic_cal_date_28,
    R.drawable.ic_cal_date_29, R.drawable.ic_cal_date_30, R.drawable.ic_cal_date_31)
