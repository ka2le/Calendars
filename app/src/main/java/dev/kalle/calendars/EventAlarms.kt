package dev.kalle.calendars

import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.*
import java.time.*
import java.time.format.DateTimeFormatter

private data class LinkedAlarm(val id: String, val time: String, val on: Boolean)

private fun Context.linkedAlarms(key: String) = buildList {
    require(hasClock()) { uiText("Install or update Clock.", "Installera eller uppdatera Clock.") }
    val uri = clockAlarms.buildUpon().appendPath(key).build()
    requireNotNull(contentResolver.query(uri, null, null, null, null)).use { rows ->
        while (rows.moveToNext()) add(LinkedAlarm(rows.getString(0), rows.getString(1), rows.getInt(2) != 0))
    }
}

@Composable
internal fun LinkedAlarmChip(time: String, on: Boolean, open: () -> Unit) {
    val state = if (on) "" else uiText(" · Off", " · Av")
    AddChip("Clock · $time$state", leading = {
        Icon(painterResource(R.drawable.ic_linked_alarm), contentDescription = null,
            modifier = Modifier.size(18.dp), tint = if (on) SkyDeep else Quiet)
    }, onClick = open)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EventAlarms(event: EventDraft, color: Color) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val key = event.alarmKey
    var adding by rememberSaveable(key) { mutableStateOf(false) }
    var lead by rememberSaveable(key) { mutableIntStateOf(if (event.allDay) -1 else 15) }
    var fixed by rememberSaveable(key) { mutableStateOf("07:00") }
    var linked by remember(key) { mutableStateOf(emptyList<LinkedAlarm>()) }
    var failure by remember(key) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val clock = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    LifecycleResumeEffect(key) {
        var read: Job? = null
        fun refresh() {
            read?.cancel()
            read = scope.launch {
                runCatching { withContext(Dispatchers.IO) { context.linkedAlarms(key) } }
                    .onSuccess { linked = it; failure = null }
                    .onFailure { if (isActive) failure = it.message }
            }
        }
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = refresh()
        }
        val watching = runCatching {
            context.contentResolver.registerContentObserver(clockAlarms, false, observer)
        }.isSuccess
        refresh()
        onPauseOrDispose {
            read?.cancel()
            if (watching) context.contentResolver.unregisterContentObserver(observer)
        }
    }
    fun open(intent: Intent) {
        try {
            check(context.hasClock()) { uiText("Install or update Clock.", "Installera eller uppdatera Clock.") }
            clock.launch(intent.setClassName(Peer.Clock.pkg, "${Peer.Clock.pkg}.MainActivity"))
            adding = false
        } catch (e: Exception) { failure = e.message; adding = true }
    }
    val reveal = remember { BringIntoViewRequester() }
    val wheels = lead < 0
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(reveal)
        .padding(start = if (event.recurring) 0.dp else 26.dp, end = 6.dp, top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            linked.forEach { alarm ->
                LinkedAlarmChip(alarm.time, alarm.on) {
                    open(Intent("dev.kalle.clock.OPEN_ALARM").putExtra("alarmId", alarm.id))
                }
            }
            if (!adding) AddChip("+ Alarm") { focus.clearFocus(); adding = true }
        }
        if (!adding) return@Column
        LaunchedEffect(wheels) { reveal.bringIntoView() }
        if (event.recurring) Text(uiText("Every occurrence", "Varje tillfälle"), style = Small, color = shade(color))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(5, 15, 30, 60, 120).forEach { minutes ->
                val amount = if (minutes < 60) "$minutes min" else "${minutes / 60} h"
                LengthChip(amount + uiText(" before", " före"), lead == minutes, color) { lead = minutes }
            }
            LengthChip(uiText("Set time", "Välj tid"), lead < 0, color) { lead = -1 }
        }
        if (wheels) TimeWheels(readTime(fixed), color, lineThrough = false) { fixed = it.format(timeFormat) }
        val zone = ZoneId.systemDefault()
        val start = event.instanceBegin ?: event.bounds().first
        val date = alarmStart(start, event.allDay).local(zone)
        val due = if (lead < 0) date.toLocalDate().atTime(readTime(fixed)).atZone(zone) else date.minusMinutes(lead.toLong())
        val passed = !due.isAfter(ZonedDateTime.now())
        if (!passed) Text(due.format(DateTimeFormatter.ofPattern("EEE d MMM · HH:mm", AppLanguage.locale)),
            style = Body, color = Ink)
        else Text(if (event.recurring) uiText("Starts with the next match", "Börjar vid nästa tillfälle")
            else uiText("Choose a future alarm time.", "Välj en framtida alarmtid."), style = Small, color = if (event.recurring) Quiet else Berry)
        failure?.let { Text(it, style = Small, color = Berry) }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
            TextButton(onClick = { adding = false }, enabled = !busy) { Text(uiText("Cancel", "Avbryt")) }
            Button(onClick = {
                busy = true
                scope.launch {
                    try {
                        val current = withContext(Dispatchers.IO) {
                            check(context.hasClock()) { uiText("Install or update Clock.", "Installera eller uppdatera Clock.") }
                            context.linkEvent(event)
                        }
                        open(current.intent().setAction("dev.kalle.clock.CREATE_ALARM")
                            .putExtra("before", lead).putExtra("time", fixed))
                    } catch (e: Exception) { failure = e.message } finally { busy = false }
                }
            }, enabled = !busy && (event.recurring || !passed),
                colors = ButtonDefaults.buttonColors(containerColor = Sun, contentColor = Ink)) {
                Text(uiText("Create alarm", "Skapa alarm"))
            }
        }
    }
}
