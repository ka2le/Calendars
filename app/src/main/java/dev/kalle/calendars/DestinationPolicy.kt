package dev.kalle.calendars

/** Creation only: never retarget an event or a retained draft when accounts change. */
data class NewEventDestination(val source:String,val notice:String?=null)

fun newEventDestination(book:Book,sources:List<Source>):NewEventDestination {
    // Non-local destinations in older books were necessarily chosen by the user.
    if(book.destinationExplicit || book.destination!="local") {
        val available=sources.any{it.id==book.destination && it.writable}
        return NewEventDestination(book.destination,if(available)null else
            "Your chosen calendar is unavailable or read-only. This draft keeps its destination; choose a writable calendar in the event or restore calendar access.")
    }
    val google=sources.filter{it.accountType=="com.google" && it.writable}
    val selected=google.filter{it.id in book.selected}
    val preferred=selected.filter{it.primary}.singleOrNull()
        ?: google.filter{it.primary}.singleOrNull()
        ?: selected.singleOrNull()
        ?: google.singleOrNull()
    if(preferred!=null)return NewEventDestination(preferred.id)
    return NewEventDestination("local",if(google.isEmpty())
        "No writable Google calendar. This device only."
        else "Several Google calendars. This device only.")
}

/** Only the implicit local fallback can be acknowledged. Keep account names out of preferences. */
internal fun NewEventDestination.fallbackKey(sources: List<Source>, canRead: Boolean, canWrite: Boolean): String? {
    if (source != "local" || notice == null) return null
    val google = sources.filter { it.accountType == "com.google" }.sortedBy { it.id }
    return "$source/$canRead/$canWrite/" + google.joinToString { "${it.id}:${it.writable}:${it.primary}" }
}
