package dev.kalle.calendars

import org.junit.Assert.*
import org.junit.Test

class PhotoResourceChecks {
    @Test fun failedNativeCloseStillReleasesEngineAndModelDescriptor() {
        val released=mutableListOf<String>()
        val conversation=IllegalStateException("Conversation is closed already.")
        val engine=IllegalStateException("Native engine close failed")
        val failure=closePhotoResources(
            AutoCloseable { released+="conversation";throw conversation },
            AutoCloseable { released+="engine";throw engine },
            AutoCloseable { released+="descriptor" })
        assertEquals(listOf("conversation","engine","descriptor"),released)
        assertSame(conversation,failure)
        assertSame(engine,failure!!.suppressed.single())
    }

    @Test fun incompletePreparationReleasesOnlyAcquiredResources() {
        var closed=0
        assertNull(closePhotoResources(null,null,AutoCloseable { closed++ }))
        assertEquals(1,closed)
        assertNull(closePhotoResources(null,null,null))
    }
}
