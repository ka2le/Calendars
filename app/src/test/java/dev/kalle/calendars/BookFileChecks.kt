package dev.kalle.calendars

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BookFileChecks {
    @get:Rule val folder = TemporaryFolder()
    private val saved = EventDraft(title = "Original")
    private val original = Book(local = listOf(saved))
    private fun open() = Store(AtomicBookFile(folder.root))

    @Test fun failedStagingPreservesPreviousBookAndRetryCommitsLatestEdit() {
        val store = open()
        store.edit(saved)
        val obstacle = folder.newFolder("calendar.json.new")
        store.edit(saved.copy(title = "First edit"))
        val latest = saved.copy(title = "Latest edit", endTime = "1")
        store.edit(latest)
        assertNotNull(store.error)
        assertEquals(latest, store.book.local.single())
        assertEquals(original, open().book)
        assertTrue(obstacle.renameTo(File(folder.root, "unblocked")))
        store.retry()
        assertNull(store.error)
        assertEquals(latest, open().book.local.single())
    }

    @Test fun failedAtomicReplacementIsReportedEvenAfterStagingSucceeds() {
        val store = open()
        val obstacle = folder.newFolder("calendar.json")
        File(obstacle, "keep").writeText("fixture")
        store.edit(saved)
        assertNotNull(store.error)
        assertEquals(original, store.book)
        assertEquals(original, Codec.decode(File(folder.root, "calendar.json.new").readText()))
        assertTrue(obstacle.renameTo(File(folder.root, "unblocked")))
        assertEquals(Book(), open().book) // An uncommitted .new alone is not a saved calendar.
        store.retry()
        assertNull(store.error)
        assertEquals(original, open().book)
    }

    @Test fun legacyBackupWinsOverInterruptedPrimaryAndStalePendingFile() {
        folder.newFile("calendar.json").writeText("interrupted")
        folder.newFile("calendar.json.new").writeText("uncommitted")
        val backup = folder.newFile("calendar.json.bak")
        backup.writeText(Codec.encode(original))
        val store = open()
        assertNull(store.error)
        assertEquals(original, store.book)
        assertFalse(backup.exists())
        val next = saved.copy(title = "After recovery")
        store.edit(next)
        assertEquals(next, open().book.local.single())
    }

    @Test fun unreadableLegacyBackupBlocksChangesAndKeepsBothFilesUntilRetry() {
        val primary = folder.newFile("calendar.json")
        primary.writeText(Codec.encode(original))
        val backup = folder.newFile("calendar.json.bak")
        backup.writeText("damaged")
        val store = open()
        assertNotNull(store.error)
        store.edit(saved.copy(title = "Blocked"))
        assertEquals(original, Codec.decode(primary.readText()))
        assertEquals("damaged", backup.readText())
        backup.writeText(Codec.encode(original))
        store.retry()
        assertNull(store.error)
        assertEquals(original, store.book)
    }
}
