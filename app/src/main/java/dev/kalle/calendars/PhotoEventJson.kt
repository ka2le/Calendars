package dev.kalle.calendars

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Recover presentation, validate extracted values, then apply the user's missing-time defaults. */
internal object PhotoEventJson {
    fun parse(raw: String, source: String, zone: String, photo: String): EventDraft {
        require(raw.length <= 32_000) { uiText("The model reply is too long. Try reading the photo again.", "Modellens svar är för långt. Försök läsa fotot igen.") }
        var body = raw.substringAfterLast("</think>").trim().trimStart('\uFEFF')
        val starts = body.indices.filter { body[it] == '{' }.take(24)
        val objects = starts.mapNotNull { start ->
            val candidate = objectText(body.substring(start)) ?: return@mapNotNull null
            runCatching { JSONObject(candidate) }.getOrNull()
                ?: runCatching { JSONObject(typographicQuotes(candidate)) }.getOrNull()
        }
        val root = objects.firstOrNull { it.has("event") || it.has("events") || it.has("title") || it.has("start_date") || it.has("startDate") || it.has("start") }
            ?: error(uiText("The model did not return an event object. Your photo is kept; try reading it again.", "Modellen returnerade ingen händelse. Fotot finns kvar. Försök läsa det igen."))
        val wrapped = root.opt("events") as? JSONArray
        require(wrapped == null || wrapped.length() == 1) { uiText("The photo contains more than one event. Use a photo of one appointment at a time.", "Fotot innehåller flera händelser. Använd ett foto med ett besök i taget.") }
        val event = root.optJSONObject("event") ?: wrapped?.optJSONObject(0) ?: root
        fun text(vararg keys: String): String = keys.firstNotNullOfOrNull { key ->
            if (!event.has(key) || event.isNull(key)) null else event.opt(key)?.takeIf { it is String || it is Number }?.toString()?.trim()?.takeUnless { it.equals("null", true) }
        }.orEmpty()
        val start = event.optJSONObject("start")
        val end = event.optJSONObject("end")
        val startStamp = text("start", "start_datetime", "startDateTime").ifBlank { start?.optString("dateTime").orEmpty() }
        val endStamp = text("end", "end_datetime", "endDateTime").ifBlank { end?.optString("dateTime").orEmpty() }
        val warnings = mutableListOf<String>()
        fun date(value: String, label: String): String {
            if (value.isBlank()) return ""
            val normalized = value.substringBefore('T').substringBefore(' ')
            val result = runCatching { LocalDate.parse(normalized) }.getOrNull()
                ?: parseDate(normalized)
                ?: Regex("^(\\d{1,2})[/-](\\d{1,2})[/-](\\d{4})$").matchEntire(normalized)?.destructured?.let { (d,m,y) ->
                    runCatching { LocalDate.of(y.toInt(),m.toInt(),d.toInt()) }.getOrNull()
                }
            if (result == null) warnings += "$label was not a valid date: $value"
            return result?.format(dateFormat).orEmpty()
        }
        fun time(value: String, label: String): String {
            if (value.isBlank()) return ""
            val part = value.substringAfter('T', value).replace('.', ':')
            val match = Regex("^(\\d{1,2}):(\\d{2})(?::\\d{2})?(?:Z|[+-]\\d{2}:?\\d{2})?$").matchEntire(part)
            val result = match?.let { runCatching { LocalTime.of(it.groupValues[1].toInt(),it.groupValues[2].toInt()) }.getOrNull() }
            if (result == null) warnings += "$label was not a valid time: $value"
            return result?.format(timeFormat).orEmpty()
        }
        val allDay = event.opt("all_day") == true || event.opt("allDay") == true
        val startDate = date(text("start_date", "startDate", "date").ifBlank { start?.optString("date").orEmpty().ifBlank { startStamp } }, "Start date")
        val startTimeValue = text("start_time", "startTime", "time").ifBlank { startStamp.substringAfter('T', "") }
        var startTime = time(startTimeValue, "Start time")
        val endDateValue = text("end_date", "endDate").ifBlank { end?.optString("date").orEmpty().ifBlank { endStamp } }
        var endDate = if (endDateValue.isBlank()) startDate else date(endDateValue, "End date")
        val endTimeValue = text("end_time", "endTime").ifBlank { endStamp.substringAfter('T', "") }
        var endTime = time(endTimeValue, "End time")
        if (!allDay) {
            if (startDate.isNotBlank() && startTimeValue.isBlank()) startTime = "12:00"
            if (endTimeValue.isBlank()) parseTime(startTime)?.let { from ->
                val until = from.plusHours(1)
                endTime = until.format(timeFormat)
                // A one-hour default includes its end date, even if the model repeated
                // the start date. Leave an invalid extracted date for review.
                if (endDateValue.isBlank() || endDate.isNotBlank()) {
                    parseDate(startDate)?.let { day ->
                        endDate = day.plusDays(if (until.isBefore(from)) 1 else 0).format(dateFormat)
                    }
                }
            }
        }
        val requestedZone = text("timezone", "time_zone", "zone").ifBlank { start?.optString("timeZone").orEmpty() }
        val validZone = requestedZone.takeIf { runCatching { ZoneId.of(it) }.isSuccess }
        if (requestedZone.isNotBlank() && validZone == null) warnings += "Check the time zone: $requestedZone"
        if (startDate.isBlank()) warnings += "Choose the appointment date."
        if (!allDay && startTime.isBlank()) warnings += "Choose the appointment start time."
        if (!allDay && endTime.isBlank()) warnings += "The letter did not give an end time. Choose one before saving."
        if (validZone == null) warnings += "Time zone uses this phone’s $zone."
        val concerns = event.optJSONArray("uncertainties") ?: root.optJSONArray("uncertainties")
        if (concerns != null) repeat(minOf(concerns.length(), 12)) { i -> concerns.optString(i).takeIf { it.isNotBlank() && it != "null" }?.let(warnings::add) }
        val title = text("title", "summary", "name").take(500)
        require(title.isNotBlank() || startDate.isNotBlank() || startTime.isNotBlank() || text("location").isNotBlank()) { uiText("No appointment details were found in the photo. Try a clearer photo.", "Inga uppgifter om besöket hittades i fotot. Prova med ett tydligare foto.") }
        return EventDraft(source=source,title=title,startDate=startDate,endDate=endDate,startTime=startTime,endTime=endTime,
            allDay=allDay,zone=validZone ?: zone,location=text("location", "venue").take(2000),notes=text("notes", "description").take(6000),
            reviewRequired=true,photo=photo,photoWarnings=warnings.distinct().joinToString("\n"))
    }

    private fun objectText(value: String): String? {
        val stack = mutableListOf<Char>(); var quote: Char? = null; var escaped = false
        value.forEachIndexed { index, c ->
            if (quote != null) {
                if (escaped) escaped=false else if (c=='\\') escaped=true else if(c==quote) quote=null
            } else when(c) {
                '"','\'' -> quote=c
                '{','[' -> stack.add(c)
                '}',']' -> {
                    if (stack.lastOrNull() != if(c=='}') '{' else '[') return null
                    stack.removeAt(stack.lastIndex)
                    if(stack.isEmpty()) return value.substring(0,index+1)
                }
            }
        }
        // A missing closing brace is recoverable; never guess an unfinished string or value.
        if(quote != null || stack.isEmpty() || value.trimEnd().lastOrNull() !in listOf('"','\'','}',']') &&
            !Regex("(?:true|false|null|\\d+)\\s*$").containsMatchIn(value)) return null
        return value.trimEnd().trimEnd(',') + stack.asReversed().joinToString("") { if(it=='{') "}" else "]" }
    }
    private fun typographicQuotes(value: String): String = value.replace('“','"').replace('”','"').replace('„','"').replace('‘','\'').replace('’','\'')
}

