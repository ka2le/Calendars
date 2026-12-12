package dev.kalle.calendars

import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/** Keep app language separate from the device locale, user data and export formats. */
internal object AppLanguage {
    private val svenska = Locale.forLanguageTag("sv-SE")
    var swedish by mutableStateOf(false)
        private set
    val locale: Locale get() = if (swedish) svenska else Locale.UK

    private fun prefs(context: Context) = context.getSharedPreferences("interface", Context.MODE_PRIVATE)
    fun restore(tag: String?) { swedish = tag == "sv" }
    private fun savedTag(context: Context) = prefs(context).getString("language", null)
    fun isSwedish(context: Context) = savedTag(context) == "sv"
    fun load(context: Context) { restore(savedTag(context)) }
    fun choose(context: Context, useSwedish: Boolean) {
        if (swedish == useSwedish) return
        prefs(context).edit().putString("language", if (useSwedish) "sv" else "en").apply()
        swedish = useSwedish
        DateWidgetProvider.updateAll(context)
    }
}

internal fun uiText(english: String, svenska: String): String = if (AppLanguage.swedish) svenska else english

/** Let Material use the same locale without recreating the activity or dropping edits. */
@Composable
internal fun LanguageContent(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val locale = AppLanguage.locale
    val localized = remember(context, configuration, locale) {
        ContextThemeWrapper(context, 0).apply {
            applyOverrideConfiguration(Configuration(configuration).apply { setLocale(locale) })
        }
    }
    CompositionLocalProvider(
        LocalContext provides localized,
        LocalConfiguration provides localized.resources.configuration,
        content = content
    )
}

@Composable
private fun LanguageChoice(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    FlowRow(modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        listOf(false to "English", true to "Svenska").forEach { (sv, label) ->
            val selected = AppLanguage.swedish == sv
            Row(
                Modifier.selectable(selected, role = Role.RadioButton) { AppLanguage.choose(context, sv) }
                    .heightIn(min = 48.dp).padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected, onClick = null,
                    colors = RadioButtonDefaults.colors(selectedColor = SkyDeep, unselectedColor = Quiet))
                Text(label, Modifier.padding(start = 8.dp), color = Ink, fontSize = 16.sp)
            }
        }
    }
}

@Composable
internal fun LanguageSetting(modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = !expanded }
                .semantics { stateDescription = if (expanded) uiText("Expanded", "Utökad") else uiText("Collapsed", "Minimerad") }
                .heightIn(min = 52.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(uiText("App language", "Appspråk"), Modifier.weight(1f), color = Ink, fontSize = 16.sp)
            if (!expanded) Text(uiText("English", "Svenska"), color = Quiet, fontSize = 15.sp)
            Spacer(Modifier.width(6.dp))
            PhotoIcon(if (expanded) "collapse" else "expand", Quiet)
        }
        if (expanded) LanguageChoice(Modifier.padding(horizontal = 12.dp))
    }
}

internal val weekdayInitials: List<String>
    get() = if (AppLanguage.swedish) listOf("M", "T", "O", "T", "F", "L", "S")
        else listOf("M", "T", "W", "T", "F", "S", "S")

// These warnings also occur in saved drafts. Leave model-supplied free text as written.
internal fun photoWarningLabel(warning: String): String {
    if (!AppLanguage.swedish) return warning
    val prefixes = mapOf(
        "Start date was not a valid date: " to "Ogiltigt startdatum: ",
        "End date was not a valid date: " to "Ogiltigt slutdatum: ",
        "Start time was not a valid time: " to "Ogiltig starttid: ",
        "End time was not a valid time: " to "Ogiltig sluttid: ",
        "Check the time zone: " to "Kontrollera tidszonen: ",
        "Time zone uses this phone’s " to "Telefonens tidszon används: "
    )
    val prefix = prefixes.keys.firstOrNull { warning.startsWith(it) } ?: return warning
    return prefixes.getValue(prefix) + warning.removePrefix(prefix)
}

// Long-lived status messages can outlive a language change. Resolve them at display time.
// Only app-authored messages enter this function. Preserve raw diagnostics.
internal fun retainedMessage(message: String): String {
    if (!AppLanguage.swedish) return message
    return when (message) {
        "Event deleted in Android Calendar Provider. Account sync is managed by Android." -> "Händelsen har tagits bort från Androids kalenderdatabas. Android hanterar synkroniseringen av kontot."
        "Event saved on this device." -> "Händelsen har sparats på enheten."
        "Submitted version saved to Android Calendar Provider. Any newer edits remain unsent. Account sync is managed by Android." -> "Den skickade versionen har sparats i Androids kalenderdatabas. Senare ändringar har inte skickats. Android hanterar synkroniseringen av kontot."
        "No system calendar editor is available. Install or enable a calendar app to edit recurring events." -> "Ingen kalenderapp är tillgänglig. Installera eller aktivera en kalenderapp för att redigera återkommande händelser."
        "Checked Android Calendar Provider: the submitted change is present. Newer edits remain unsent." -> "Ändringen finns i Androids kalenderdatabas. Senare ändringar har inte skickats."
        "Your chosen calendar is unavailable or read-only. This draft keeps its destination; choose a writable calendar in the event or restore calendar access." -> "Den valda kalendern är otillgänglig eller skrivskyddad. Utkastet ligger kvar i den. Välj en kalender som går att redigera i händelsen eller återställ kalenderåtkomsten."
        "No writable Google calendar is available. This event is on this device. Choose its calendar in the event, or restore Google calendar access from Calendars above." -> "Det finns ingen Google-kalender som går att redigera. Händelsen finns på den här enheten. Välj kalender i händelsen eller återställ åtkomsten till Google under Kalendrar ovan."
        "Several Google calendars are available. This event is on this device until you choose its calendar in the event; that choice becomes the default for new events." -> "Det finns flera Google-kalendrar. Händelsen finns på den här enheten tills du väljer kalender i händelsen. Den kalendern blir sedan förvald för nya händelser."
        "Enter a photo prompt or restore app default." -> "Ange en fotoinstruktion eller återställ standardinstruktionen."
        "Choose an image model." -> "Välj en bildmodell."
        "Preparing image model…" -> "Förbereder bildmodellen…"
        "Image model ready" -> "Bildmodellen är klar"
        "Opening photo…" -> "Öppnar foto…"
        "Reading appointment details…" -> "Läser uppgifter om besöket…"
        "Model access failed." -> "Det gick inte att komma åt modellen."
        "This model is unavailable. Choose its file or allow its folder again." -> "Modellen är inte tillgänglig. Välj filen eller ge åtkomst till mappen igen."
        "The model is incomplete. Choose a complete .litertlm file." -> "Modellen är ofullständig. Välj en fullständig .litertlm-fil."
        "Choose a LiteRT-LM image model (.litertlm), such as Gemma 4 E4B." -> "Välj en bildmodell för LiteRT-LM (.litertlm), till exempel Gemma 4 E4B."
        "Cannot open this model. Choose its file again." -> "Det går inte att öppna modellen. Välj filen igen."
        "Choose a LiteRT-LM language model." -> "Välj en språkmodell för LiteRT-LM."
        "This bundle cannot read images with this app. Choose an image-capable CPU/GPU LiteRT model." -> "Modellpaketet kan inte läsa bilder i appen. Välj en LiteRT-modell för CPU eller GPU med bildstöd."
        "Could not retain model access." -> "Det gick inte att behålla åtkomsten till modellen."
        "Cannot read the model folder. Allow it again." -> "Det går inte att läsa modellmappen. Ge åtkomst igen."
        "This folder is too large to scan. Choose the folder containing your models." -> "Mappen är för stor för att söka igenom. Välj mappen som innehåller dina modeller."
        "Choose a model folder on this phone or SD card." -> "Välj en modellmapp på telefonen eller SD-kortet."
        "Allow a model folder first." -> "Ge först åtkomst till en modellmapp."
        "The model download has an unexpected size." -> "Den hämtade modellen har en oväntad storlek."
        "The model is incomplete or failed verification. Download it again." -> "Modellen är ofullständig eller kunde inte verifieras. Hämta den igen."
        "Unexpected model download size." -> "Oväntad storlek på den hämtade modellen."
        "Cannot finish the downloaded model." -> "Det går inte att slutföra hämtningen av modellen."
        "Calendar write permission is required. Your edits remain unsent." -> "Skrivbehörighet för kalendern krävs. Ändringarna har inte skickats."
        "The previous write was interrupted. Check its outcome before retrying." -> "Den förra skrivningen avbröts. Kontrollera om ändringen sparades innan du försöker igen."
        "The original calendar is unavailable. Restore its account or access before checking again." -> "Ursprungskalendern är inte tillgänglig. Återställ kontot eller åtkomsten innan du kontrollerar igen."
        "No confirmed addition found. Keep this draft and check the original calendar; another Add is blocked to avoid duplicates." -> "Det gick inte att bekräfta att händelsen lades till. Behåll utkastet och kontrollera ursprungskalendern. Det går inte att lägga till händelsen igen eftersom det kan skapa dubbletter."
        "The event is missing. Restore its original calendar before checking again." -> "Händelsen saknas. Återställ ursprungskalendern innan du kontrollerar igen."
        "Multiple matching events found; check the original calendar." -> "Flera matchande händelser hittades. Kontrollera ursprungskalendern."
        "The event's original calendar changed" -> "Händelsens ursprungliga kalender har ändrats"
        "This event is now recurring. Use the system calendar editor." -> "Händelsen är nu återkommande. Använd enhetens kalenderapp."
        "The added event changed. Check it in the original calendar before continuing." -> "Den tillagda händelsen har ändrats. Kontrollera den i ursprungskalendern innan du fortsätter."
        else -> message
    }
}
