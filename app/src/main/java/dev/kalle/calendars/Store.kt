package dev.kalle.calendars
import android.content.Context
import androidx.compose.runtime.*
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

internal interface BookFile {
    fun read(): String?
    fun write(data: String)
}

internal class AtomicBookFile(directory: File) : BookFile {
    private val file = File(directory, "calendar.json")
    private val pending = File(directory, "calendar.json.new")
    private val backup = File(directory, "calendar.json.bak")

    private fun replaceWith(source: File) {
        Files.move(source.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }

    override fun read(): String? = when {
        // Older AtomicFile versions leave the last committed book in .bak after interruption.
        !Files.notExists(backup.toPath()) -> backup.readText().also {
            Codec.decode(it)
            replaceWith(backup)
        }
        Files.notExists(file.toPath()) -> null
        else -> file.readText()
    }

    // AtomicFile.finishWrite can silently log sync or replacement failures. Both must succeed.
    override fun write(data: String) {
        pending.outputStream().use { out ->
            out.write(data.toByteArray())
            out.fd.sync()
        }
        replaceWith(pending)
    }
}

class Store internal constructor(private val file: BookFile, private val saved: () -> Unit = {}) {
 constructor(context: Context) : this(AtomicBookFile(context.filesDir), { AlarmChanges.local(context.applicationContext) })
 companion object {
     // An event opened from Clock can sit above another Calendar activity.
     private var shared: Store? = null
     fun get(context: Context) = shared ?: Store(context.applicationContext).also { shared = it }
 }
 private var unreadable=false
 val retryLabel: String get() = if (unreadable) uiText("Retry opening local events", "Försök öppna lokala händelser igen") else uiText("Retry saving", "Försök spara igen")
 private var failure by mutableStateOf<Pair<String, String>?>(null)
    val error: String? get() = failure?.let { uiText(it.first, it.second) }
 var book by mutableStateOf(load());private set
 private fun load():Book=try{file.read()?.let(Codec::decode) ?: Book()}catch(e:Exception){unreadable=true;failure = "Calendar data could not be opened. The original is kept. ${e.message}" to "Det gick inte att öppna kalenderdata. Originalet finns kvar. ${e.message}";Book()}
 fun retry(){if(unreadable){unreadable=false;failure = null;book=load()}else change{it}}
 fun change(f:(Book)->Book){if(unreadable){failure = "Calendar data is unreadable. Retry opening before editing." to "Kalenderdata går inte att läsa. Försök öppna igen innan du redigerar.";return};try{val next=f(book);book=next;file.write(Codec.encode(next));failure = null;saved()}catch(e:Exception){failure = "Could not save calendar: ${e.message}" to "Det gick inte att spara kalendern. ${e.message}"}}

    // Receipts must reach disk before a submitted draft can disappear or the journal can clear.
    internal fun acceptReceipt(submitted: EventDraft, saved: EventDraft, deleted: Boolean) {
        check(!unreadable) { error.orEmpty() }
        val next = book.acceptWritten(submitted, saved, deleted)
        val data = Codec.encode(next)
        file.write(data)
        check(file.read() == data) { uiText("Could not verify the local save.", "Det gick inte att verifiera den lokala lagringen.") }
        book = next
        failure = null
    }

 fun edit(e:EventDraft){change{b->if(e.source=="local"&&e.providerId==null&&!e.reviewRequired)b.copy(local=if(b.local.any{it.id==e.id})b.local.map{if(it.id==e.id)e else it}else b.local+e,drafts=b.drafts.filterNot{it.id==e.id})else b.copy(local=b.local.filterNot{it.id==e.id},drafts=if(b.drafts.any{it.id==e.id})b.drafts.map{if(it.id==e.id)e else it}else b.drafts+e)}}
}
