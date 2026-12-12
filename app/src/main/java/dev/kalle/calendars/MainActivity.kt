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
import java.time.YearMonth

class MainActivity : ComponentActivity() {
    internal val photoAi: PhotoEventModel by viewModels()
    lateinit var store: Store; lateinit var device: DeviceCalendars
    var month: YearMonth = YearMonth.now()
    /** Refreshed whenever the app comes back, so a calendar left open overnight moves to the new day. */
    var today by mutableStateOf(LocalDate.now()); private set
    private var observerRegistered = false
    fun watch() { if (device.canRead() && !observerRegistered) runCatching { contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer); observerRegistered = true } }
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) { override fun onChange(selfChange: Boolean) { device.refresh(month) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLanguage.load(this)
        val clear = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(clear, clear), navigationBarStyle = SystemBarStyle.light(clear, clear))
        store = Store(this); device = DeviceCalendars(this); watch()
        LauncherIcon.schedule(applicationContext)
        setContent { LanguageContent { CalendarTheme { CalendarApp(this, store, device) } } }
    }
    override fun onResume() {
        super.onResume(); today = LocalDate.now()
        // Opening the app repairs schedules after force-stop and refreshes any already-hosted widgets.
        LauncherIcon.schedule(applicationContext)
        DateWidgetProvider.updateAll(applicationContext)
        if (::device.isInitialized) { watch(); device.refresh(month) }
    }
    /** The launcher icon changes once the app is in the background, never under the user's hand. */
    override fun onStop() { if (!isChangingConfigurations) photoAi.stopped(); super.onStop(); LauncherIcon.sync(applicationContext) }
    override fun onDestroy() { if (observerRegistered) contentResolver.unregisterContentObserver(observer); device.close(); super.onDestroy() }
}
