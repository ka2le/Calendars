package dev.kalle.calendars

import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    internal val fromClock by lazy { callingPackage == Peer.Clock.pkg && Peer.Clock.trusted(packageManager) }
    internal val pickingAlarm get() = fromClock && intent.action == "dev.kalle.calendars.PICK_ALARM_EVENT"
    internal val clockEvent get() = if (fromClock) intent.getStringExtra("event") else null
    internal val photoAi: PhotoEventModel by viewModels()
    internal val edits: EditHistory by viewModels()
    internal var restoringPage = false
        private set
    lateinit var store: Store; lateinit var device: DeviceCalendars
    /** Refreshed whenever the app comes back, so a calendar left open overnight moves to the new day. */
    var today by mutableStateOf(LocalDate.now()); private set
    internal val calendarObservation = CalendarObservation(
        canRead = { device.canRead() },
        reload = { device.refresh() },
        register = { changed ->
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = changed()
            }
            contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
            AutoCloseable { contentResolver.unregisterContentObserver(observer) }
        }
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        restoringPage = savedInstanceState != null
        AppLanguage.load(this)
        val clear = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(clear, clear), navigationBarStyle = SystemBarStyle.light(clear, clear))
        store = Store.get(this); device = DeviceCalendars(this, store)
        LauncherIcon.schedule(applicationContext)
        setContent { LanguageContent { CalendarTheme { CalendarApp(this, store, device) } } }
    }
    override fun onStart() {
        super.onStart()
        calendarObservation.start()
    }
    override fun onResume() {
        super.onResume(); today = LocalDate.now()
        // Opening the app repairs schedules after force-stop and refreshes any already-hosted widgets.
        LauncherIcon.schedule(applicationContext)
        DateWidgetProvider.updateAll(applicationContext)
        calendarObservation.refresh()
    }
    /** The launcher icon changes once the app is in the background, never under the user's hand. */
    override fun onStop() {
        calendarObservation.stop()
        if (!isChangingConfigurations) photoAi.stopped()
        super.onStop()
        LauncherIcon.sync(applicationContext)
    }
    override fun onDestroy() { calendarObservation.stop(); device.close(); super.onDestroy() }
}

/** Activity and provider callbacks all run on the main thread. Keep watching while paused but visible. */
internal class CalendarObservation(
    private val canRead: () -> Boolean,
    private val reload: () -> Unit,
    private val register: (() -> Unit) -> AutoCloseable
) {
    private var started = false
    private var subscription: AutoCloseable? = null

    fun start() {
        started = true
        updateRegistration()
    }

    /** Resume and permission results must also clear old device data if access was revoked. */
    fun refresh() {
        if (!started) return
        updateRegistration()
        reload()
    }

    fun stop() {
        started = false
        unsubscribe()
    }

    private fun updateRegistration() {
        if (!canRead()) {
            unsubscribe()
        } else if (subscription == null) {
            // Unregistering cannot retract a change already queued on the main handler.
            var active = true
            val observer = runCatching { register { if (active) refresh() } }.getOrNull() ?: return
            subscription = AutoCloseable {
                active = false
                observer.close()
            }
        }
    }

    private fun unsubscribe() {
        subscription?.close()
        subscription = null
    }
}
