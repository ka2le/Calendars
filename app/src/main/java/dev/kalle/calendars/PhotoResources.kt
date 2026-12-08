package dev.kalle.calendars

/** Release in dependency order without turning a handled model failure into an app crash. */
internal fun closePhotoResources(vararg resources: AutoCloseable?): Throwable? {
    var failure: Throwable?=null
    for(resource in resources) try { resource?.close() } catch(t: Throwable) {
        if(failure==null) failure=t else if(t!==failure) failure.addSuppressed(t)
    }
    return failure
}
