package dev.kalle.calendars

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.*
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.provider.CalendarContract as C
import kotlinx.coroutines.*
import java.time.*

internal val clockAlarms get() = Uri.parse("content://${Peer.Clock.pkg}.calendar/v1/alarms")

internal fun Context.hasClock() = Peer.Clock.trusted(packageManager) &&
    packageManager.resolveContentProvider(clockAlarms.authority!!, 0)?.packageName == Peer.Clock.pkg

internal data class AlarmEvent(val key: String, val title: String, val recurring: Boolean, val starts: List<Long>,
                               val allDayStarts: Set<Long> = emptySet()) {
    fun intent() = Intent().putExtra("event", key).putExtra("title", title)
        .putExtra("recurring", recurring).putExtra("starts", starts.toLongArray())
        .putExtra("allDayStarts", allDayStarts.toLongArray())
}

private fun singleEvent(key: String, title: String, start: Long, allDay: Boolean) =
    AlarmEvent(key, title, false, listOf(start), if (allDay) setOf(start) else emptySet())

// Android stores all-day dates in UTC. Clock should use the named day even west of Greenwich.
internal fun alarmStart(begin: Long, allDay: Boolean, zone: ZoneId = ZoneId.systemDefault()) =
    if (!allDay) begin else Instant.ofEpochMilli(begin).atZone(ZoneOffset.UTC).toLocalDate().epoch(zone)

private fun Context.alarmLinks() = getSharedPreferences("alarm-events", Context.MODE_PRIVATE)

internal fun Context.linkEvent(event: EventDraft): AlarmEvent {
    val key = event.alarmKey
    val current = checkNotNull(readAlarmEvent(key)) { uiText("Event unavailable", "Händelsen är inte tillgänglig") }
    check(alarmLinks().edit().putBoolean(key, true).commit())
    if (event.providerId != null) AlarmEventJob.watch(this)
    return current
}

private fun Context.readAlarmEvent(key: String): AlarmEvent? {
    if (key.startsWith("local:")) {
        val book = AtomicBookFile(filesDir).read()?.let(Codec::decode) ?: return null
        val e = book.local.firstOrNull { it.alarmKey == key && it.problem() == null } ?: return null
        return singleEvent(key, e.title, alarmStart(e.bounds().first, e.allDay), e.allDay)
    }
    val parts = key.split(':')
    require(parts.size == 3 && parts.first() == "device")
    val calendar = parts[1].toLong().toString()
    val series = parts[2].toLong()
    val resolver = contentResolver
    val title: String
    val recurring: Boolean
    val masterStart: Long
    val syncId: String?
    requireNotNull(resolver.query(ContentUris.withAppendedId(C.Events.CONTENT_URI, series), arrayOf(
        C.Events.TITLE, C.Events.RRULE, C.Events.RDATE, C.Events.DTSTART, C.Events.ALL_DAY,
        C.Events.STATUS, C.Events.DELETED, C.Events.CALENDAR_ID, C.Events._SYNC_ID, C.Events.SELF_ATTENDEE_STATUS
    ), null, null, null)).use { row ->
        if (!row.moveToFirst() || row.getString(7) != calendar || row.getInt(6) != 0 ||
            row.getInt(5) == C.Events.STATUS_CANCELED) return null
        title = row.getString(0).orEmpty().ifBlank { uiText("Untitled event", "Namnlös händelse") }
        recurring = !row.getString(1).isNullOrBlank() || !row.getString(2).isNullOrBlank()
        masterStart = alarmStart(row.getLong(3), row.getInt(4) != 0)
        syncId = row.getString(8)
        if (!recurring) {
            if (row.getInt(9) == C.Attendees.ATTENDEE_STATUS_DECLINED) return null
            return singleEvent(key, title, masterStart, row.getInt(4) != 0)
        }
    }

    // Query the actual expansion, including exceptions which have their own EVENT_ID.
    // Keep a rolling window independent of the month currently on screen.
    val from = maxOf(LocalDate.now().minusDays(2).epoch(ZoneId.systemDefault()), masterStart - 2 * 86_400_000L)
    val uri = C.Instances.CONTENT_URI.buildUpon().apply {
        ContentUris.appendId(this, from)
        ContentUris.appendId(this, from + 400 * 86_400_000L)
    }.build()
    val where = "${C.Instances.CALENDAR_ID}=? AND (${C.Instances.EVENT_ID}=? OR ${C.Instances.ORIGINAL_ID}=?" +
        (if (syncId.isNullOrEmpty()) ")" else " OR ${C.Instances.ORIGINAL_SYNC_ID}=?)")
    val args = listOfNotNull(calendar, series.toString(), series.toString(), syncId?.takeIf { it.isNotEmpty() })
    val starts = sortedSetOf<Long>()
    val allDayStarts = mutableSetOf<Long>()
    requireNotNull(resolver.query(uri, arrayOf(C.Instances.BEGIN, C.Instances.ALL_DAY,
        C.Instances.STATUS, C.Instances.SELF_ATTENDEE_STATUS),
        where, args.toTypedArray(), "${C.Instances.BEGIN} ASC")).use { rows ->
        while (starts.size < 128 && rows.moveToNext()) {
            if (rows.getInt(2) == C.Events.STATUS_CANCELED || rows.getInt(3) == C.Attendees.ATTENDEE_STATUS_DECLINED) continue
            val allDay = rows.getInt(1) != 0
            val start = alarmStart(rows.getLong(0), allDay)
            starts += start
            if (allDay) allDayStarts += start
        }
    }
    return AlarmEvent(key, title, true, starts.toList(), allDayStarts)
}

/** Clock gets only the title and dates of events the user explicitly connected. */
class AlarmEventsProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): MatrixCursor {
        val app = requireNotNull(context)
        val pm = app.packageManager
        if (callingPackage != Peer.Clock.pkg || pm.getPackagesForUid(Binder.getCallingUid())?.singleOrNull() != Peer.Clock.pkg ||
            !Peer.Clock.trusted(pm)) throw SecurityException("Clock only")
        val key = requireNotNull(uri.lastPathSegment)
        require(uri.pathSegments == listOf("v1", "events", key) && app.alarmLinks().getBoolean(key, false))
        val token = Binder.clearCallingIdentity()
        try {
            val event = app.readAlarmEvent(key)
            if (key.startsWith("device:")) AlarmEventJob.watch(app)
            return MatrixCursor(arrayOf("title", "recurring", "start", "allDay")).apply {
                if (event != null) {
                    if (event.starts.isEmpty()) addRow(arrayOf<Any?>(event.title, 1, null, 0))
                    else for (start in event.starts) addRow(arrayOf<Any>(event.title, if (event.recurring) 1 else 0,
                        start, if (start in event.allDayStarts) 1 else 0))
                }
            }
        } finally { Binder.restoreCallingIdentity(token) }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
    override fun getType(uri: Uri): String? = null
}

private suspend fun Context.notifyClock() = withContext(Dispatchers.IO) {
    if (hasClock()) contentResolver.call(clockAlarms, "refresh", null, null)
}

internal object AlarmChanges {
    private var pending: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    fun local(context: Context) {
        pending?.cancel()
        pending = scope.launch {
            delay(350)
            if (context.alarmLinks().all.keys.any { it.startsWith("local:") })
                runCatching { context.notifyClock() }
        }
    }
}

/** Android runs this observer even when the Calendar screen is closed. */
class AlarmEventJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = CoroutineScope(Dispatchers.Main).launch {
            runCatching { notifyClock() }
            if (isActive) {
                watch(this@AlarmEventJob, replace = true)
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }

    companion object {
        private const val ID = 39072
        fun watch(c: Context, replace: Boolean = false) {
            val jobs = c.getSystemService(JobScheduler::class.java)
            if (!replace && jobs.getPendingJob(ID) != null) return
            jobs.schedule(JobInfo.Builder(ID, ComponentName(c, AlarmEventJob::class.java))
                .addTriggerContentUri(JobInfo.TriggerContentUri(C.CONTENT_URI, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
                .setTriggerContentUpdateDelay(1000).setTriggerContentMaxDelay(5000).build())
        }
    }
}
