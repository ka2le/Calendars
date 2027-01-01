package dev.kalle.calendars

import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarObservationChecks {
    private var allowed = true
    private var registrationFails = false
    private val callbacks = mutableListOf<() -> Unit>()
    private var closed = 0
    private val reloads = mutableListOf<Boolean>()
    private val observation = CalendarObservation(
        canRead = { allowed },
        reload = { reloads += allowed },
        register = { changed ->
            if (registrationFails) throw SecurityException()
            callbacks += changed
            AutoCloseable { closed++ }
        }
    )

    @Test fun queuedChangesAreIgnoredWhileStoppedAndAfterRestart() {
        observation.start()
        observation.refresh()
        val first = callbacks.single()
        first()
        assertEquals(2, reloads.size)
        observation.stop()
        observation.stop()
        assertEquals(1, closed)
        repeat(100) { first() }
        observation.refresh() // delayed permission result
        assertEquals(2, reloads.size)
        assertEquals(1, callbacks.size)

        observation.start()
        observation.refresh()
        first()
        assertEquals(3, reloads.size)
        assertEquals(2, callbacks.size)
        callbacks.last()()
        assertEquals(4, reloads.size)
    }

    @Test fun permissionChangesRefreshDataAndReplaceTheObserver() {
        allowed = false
        observation.start()
        observation.refresh()
        assertEquals(0, callbacks.size)
        allowed = true
        observation.refresh()
        val granted = callbacks.single()
        allowed = false
        granted()
        assertEquals(1, closed)
        granted()
        allowed = true
        observation.refresh()
        assertEquals(2, callbacks.size)
        assertEquals(listOf(false, true, false, true), reloads)
    }

    @Test fun failedRegistrationStillAllowsAReadAndRetriesOnResume() {
        registrationFails = true
        observation.start()
        observation.refresh()
        assertEquals(1, reloads.size)
        registrationFails = false
        observation.refresh()
        callbacks.single()()
        assertEquals(3, reloads.size)
    }
}
