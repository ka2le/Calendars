package dev.kalle.calendars

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * The launcher icon shows today's date over its month's scene (design/icon-final). A launcher icon is a static
 * resource, so every date has its own activity-alias and exactly one is enabled. The app installs with the
 * neutral `.Launcher` entry; the first switch replaces it with today's.
 */
object LauncherIcon {
    private const val DAY_CHANGED = "dev.kalle.calendars.action.DAY_CHANGED"
    private const val TAG = "CalendarDate"
    internal const val REFRESH_JOB_ID = 2401
    private const val REFRESH_INTERVAL = 30 * 60_000L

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
            val launchers = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName)
            @Suppress("DEPRECATION")
            val old = pm.queryIntentActivities(launchers, 0)
                .map { ComponentName(it.activityInfo.packageName, it.activityInfo.name) }
                .filter { it != today }
            val needsToday = pm.getComponentEnabledSetting(today) != PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            if (Build.VERSION.SDK_INT >= 33) {
                // One package change prevents a transient duplicate launcher entry on newer Android versions.
                val changes = buildList {
                    if (needsToday) add(PackageManager.ComponentEnabledSetting(today, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP))
                    old.forEach { add(PackageManager.ComponentEnabledSetting(it, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)) }
                }
                if (changes.isNotEmpty()) pm.setComponentEnabledSettings(changes)
            } else {
                // On older Android versions enable the replacement before removing the previous entry.
                if (needsToday) pm.setComponentEnabledSetting(today, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
                old.forEach { pm.setComponentEnabledSetting(it, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP) }
            }
        }.onFailure { Log.w(TAG, "Could not update today's launcher icon", it) }
        runCatching { DateWidgetProvider.updateAll(context) }
            .onFailure { Log.w(TAG, "Could not refresh the date widget", it) }
        schedule(context)
    }

    /** No exact-alarm or notification permission: the OS may defer background delivery. */
    fun schedule(context: Context) {
        runCatching {
            val alarms = context.getSystemService(AlarmManager::class.java) ?: return@runCatching
            val intent = PendingIntent.getBroadcast(context, 0, Intent(context, DayReceiver::class.java).setAction(DAY_CHANGED),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            // Unlike setWindow, this can be delivered during Doze. It is still deliberately inexact.
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextDateRefresh(ZonedDateTime.now()), intent)
        }.onFailure { Log.w(TAG, "Could not schedule the midnight date refresh", it) }
        runCatching {
            val jobs = context.getSystemService(JobScheduler::class.java) ?: return@runCatching
            // Do not replace a healthy periodic job: doing so on each app/widget update postpones its window.
            if (jobs.getPendingJob(REFRESH_JOB_ID) == null) {
                val job = JobInfo.Builder(REFRESH_JOB_ID, ComponentName(context, DateRefreshJob::class.java))
                    .setPeriodic(REFRESH_INTERVAL)
                    .setPersisted(true)
                    .build()
                if (jobs.schedule(job) != JobScheduler.RESULT_SUCCESS) Log.w(TAG, "Date refresh fallback was not scheduled")
            }
        }.onFailure { Log.w(TAG, "Could not schedule the date refresh fallback", it) }
    }
}

/** Local midnight rather than a fixed 24-hour delay, including daylight-saving and zone changes. */
internal fun nextDateRefresh(now: ZonedDateTime): Long =
    now.toLocalDate().plusDays(1).atStartOfDay(now.zone).toInstant().toEpochMilli() + 1_000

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
