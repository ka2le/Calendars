package dev.kalle.calendars

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import java.util.UUID
import kotlin.math.cos
import kotlin.math.sin

@Composable internal fun PhotoIcon(kind: String,color: Color=Ink) {
    Canvas(Modifier.size(24.dp)) {
        val w=size.width;val h=size.height;val stroke=Stroke(1.8.dp.toPx(),cap=StrokeCap.Round)
        when(kind) {
            "camera" -> {
                drawRoundRect(color,Offset(w*.08f,h*.27f),Size(w*.84f,h*.58f),CornerRadius(w*.1f),style=stroke)
                drawCircle(color,w*.17f,Offset(w*.5f,h*.55f),style=stroke)
                drawPath(Path().apply { moveTo(w*.28f,h*.27f);lineTo(w*.34f,h*.15f);lineTo(w*.65f,h*.15f);lineTo(w*.72f,h*.27f) },color,style=stroke)
            }
            "image" -> {
                drawRoundRect(color,Offset(w*.12f,h*.12f),Size(w*.76f,h*.76f),CornerRadius(w*.08f),style=stroke)
                drawCircle(color,w*.06f,Offset(w*.67f,h*.34f))
                drawPath(Path().apply { moveTo(w*.15f,h*.74f);lineTo(w*.4f,h*.44f);lineTo(w*.6f,h*.65f);lineTo(w*.7f,h*.55f);lineTo(w*.86f,h*.75f) },color,style=stroke)
            }
            "settings" -> {
                drawCircle(color,w*.3f,style=stroke);drawCircle(color,w*.1f,style=stroke)
                repeat(8) { val a=it*Math.PI/4;drawLine(color,Offset((w*.5+w*.3*cos(a)).toFloat(),(h*.5+h*.3*sin(a)).toFloat()),Offset((w*.5+w*.41*cos(a)).toFloat(),(h*.5+h*.41*sin(a)).toFloat()),strokeWidth=2.dp.toPx(),cap=StrokeCap.Round) }
            }
            "folder" -> drawPath(Path().apply { moveTo(w*.1f,h*.8f);lineTo(w*.1f,h*.22f);lineTo(w*.4f,h*.22f);lineTo(w*.51f,h*.34f);lineTo(w*.9f,h*.34f);lineTo(w*.9f,h*.8f);close() },color,style=stroke)
            "file" -> {
                drawPath(Path().apply { moveTo(w*.22f,h*.1f);lineTo(w*.59f,h*.1f);lineTo(w*.8f,h*.31f);lineTo(w*.8f,h*.9f);lineTo(w*.22f,h*.9f);close();moveTo(w*.59f,h*.1f);lineTo(w*.59f,h*.31f);lineTo(w*.8f,h*.31f) },color,style=stroke)
                drawLine(color,Offset(w*.37f,h*.56f),Offset(w*.65f,h*.56f),strokeWidth=stroke.width,cap=StrokeCap.Round)
            }
            "close" -> {
                drawLine(color,Offset(w*.27f,h*.27f),Offset(w*.73f,h*.73f),strokeWidth=stroke.width,cap=StrokeCap.Round)
                drawLine(color,Offset(w*.73f,h*.27f),Offset(w*.27f,h*.73f),strokeWidth=stroke.width,cap=StrokeCap.Round)
            }
            "external" -> {
                drawPath(Path().apply { moveTo(w*.45f,h*.2f);lineTo(w*.8f,h*.2f);lineTo(w*.8f,h*.55f);moveTo(w*.8f,h*.2f);lineTo(w*.4f,h*.6f);moveTo(w*.25f,h*.2f);lineTo(w*.15f,h*.2f);lineTo(w*.15f,h*.85f);lineTo(w*.8f,h*.85f);lineTo(w*.8f,h*.73f) },color,style=stroke)
            }
            "download" -> {
                drawLine(color,Offset(w*.5f,h*.12f),Offset(w*.5f,h*.65f),strokeWidth=stroke.width,cap=StrokeCap.Round)
                drawPath(Path().apply { moveTo(w*.29f,h*.44f);lineTo(w*.5f,h*.66f);lineTo(w*.71f,h*.44f) },color,style=stroke)
                drawPath(Path().apply { moveTo(w*.16f,h*.7f);lineTo(w*.16f,h*.87f);lineTo(w*.84f,h*.87f);lineTo(w*.84f,h*.7f) },color,style=stroke)
            }
            "refresh" -> { drawArc(color,35f,290f,false,Offset(w*.2f,h*.2f),Size(w*.6f,h*.6f),style=stroke);drawPath(Path().apply { moveTo(w*.8f,h*.14f);lineTo(w*.8f,h*.4f);lineTo(w*.57f,h*.32f) },color,style=stroke) }
            "back" -> drawPath(Path().apply { moveTo(w*.63f,h*.2f);lineTo(w*.33f,h*.5f);lineTo(w*.63f,h*.8f) },color,style=stroke)
            "expand" -> drawPath(Path().apply { moveTo(w*.2f,h*.37f);lineTo(w*.5f,h*.67f);lineTo(w*.8f,h*.37f) },color,style=stroke)
            "collapse" -> drawPath(Path().apply { moveTo(w*.2f,h*.63f);lineTo(w*.5f,h*.33f);lineTo(w*.8f,h*.63f) },color,style=stroke)
            "check" -> drawPath(Path().apply { moveTo(w*.2f,h*.5f);lineTo(w*.42f,h*.72f);lineTo(w*.83f,h*.28f) },color,style=stroke)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun PhotoIconButton(label: String,kind: String,enabled: Boolean=true,onClick: ()->Unit) {
    TooltipBox(positionProvider=TooltipDefaults.rememberPlainTooltipPositionProvider(),tooltip={ PlainTooltip { Text(label) } },state=rememberTooltipState()) {
        IconButton(onClick=onClick,enabled=enabled,modifier=Modifier.size(48.dp).semantics { contentDescription=label }) { PhotoIcon(kind,if(enabled) Ink else Quiet) }
    }
}

/** Camera and recent images are direct system actions; model preparation starts before leaving this page. */
@Composable internal fun PhotoEventAction(ai: PhotoEventModel,source: String,sources: List<Source>,settings: ()->Unit) {
    val context=LocalContext.current
    val read by ai.state.collectAsStateWithLifecycle()
    val models by ai.models.state.collectAsStateWithLifecycle()
    val calendarEmail=photoCalendarEmail(source,sources)
    var menu by remember { mutableStateOf(false) }
    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    val images=rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if(uri==null) ai.pickerCancelled() else ai.imagePicked(uri)
    }
    val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri=cameraUri?.let(Uri::parse);cameraUri=null
        if(success && uri!=null) ai.imagePicked(uri)
        else { uri?.let { runCatching { context.contentResolver.delete(it,null,null) } };ai.pickerCancelled() }
    }
    Box {
        PhotoIconButton(uiText("Event from photo", "Händelse från foto"),"camera",!read.reading) { menu=true }
        DropdownMenu(menu,{ menu=false },modifier=Modifier.widthIn(max=320.dp)) {
            DropdownMenuItem(text={ Text(uiText("Take photo", "Ta foto"),style=Body) },leadingIcon={ PhotoIcon("camera") },onClick={
                menu=false
                if(!ai.beginSelection(source,calendarEmail)) settings() else try {
                    val directory=File(context.cacheDir,"camera").apply { mkdirs() }
                    val file=File(directory,"${UUID.randomUUID()}.jpg")
                    val uri=FileProvider.getUriForFile(context,"${context.packageName}.photos",file)
                    cameraUri=uri.toString();camera.launch(uri)
                } catch(e: Exception) { ai.cameraFailed(e.message.orEmpty()) }
            })
            DropdownMenuItem(text={ Text(uiText("Recent images", "Senaste bilderna"),style=Body) },leadingIcon={ PhotoIcon("image") },onClick={
                menu=false
                if(!ai.beginSelection(source,calendarEmail)) settings() else try { images.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                catch(e: Exception) { ai.cameraFailed(e.message.orEmpty()) }
            })
            HorizontalDivider(Modifier.padding(vertical=4.dp),color=Quiet.copy(alpha=.15f))
            DropdownMenuItem(text={ Text(models.model?.name?.removeSuffix(".litertlm") ?: uiText("Choose image model", "Välj bildmodell"),style=Small,color=Ink,
                maxLines=2,overflow=TextOverflow.Ellipsis) },trailingIcon={ PhotoIcon("settings") },
                modifier=Modifier.semantics { contentDescription=(if (AppLanguage.swedish) "Bildmodell: ${models.model?.name ?: "ingen vald"}. Konfigurera bildmodell" else "Image model: ${models.model?.name ?: "not selected"}. Configure image model") },
                onClick={ menu=false;settings() })
        }
    }
}

@Composable internal fun PhotoModelSettingsPage(ai: PhotoEventModel,close: ()->Unit) {
    val context=LocalContext.current
    val state by ai.models.state.collectAsStateWithLifecycle()
    val prompt by ai.prompt.collectAsStateWithLifecycle()
    var promptOpen by rememberSaveable { mutableStateOf(prompt.isBlank()) }
    var downloadAfterFolder by rememberSaveable { mutableStateOf(false) }
    var linkError by remember { mutableStateOf<String?>(null) }
    val folder=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val download=downloadAfterFolder;downloadAfterFolder=false
        if(uri!=null) ai.models.chooseFolder(uri,download)
    }
    val file=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if(uri!=null) ai.models.import(uri) }
    val openSource: ()->Unit={
        try { context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(PhotoModels.MODEL_PAGE))) }
        catch(e: Exception) { linkError=(if (AppLanguage.swedish) "Det gick inte att öppna modellkällan. ${e.message}" else "Could not open the model source. ${e.message}") }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
            PhotoIconButton(uiText("Back to calendar", "Tillbaka till kalendern"),"back",onClick=close)
            Text(uiText("Image model", "Bildmodell"),Modifier.weight(1f),style=Body.copy(fontWeight=FontWeight.SemiBold),color=Ink)
            PhotoIconButton(uiText("Choose model file", "Välj modellfil"),"file",!state.busy) { file.launch(arrayOf("*/*")) }
        }
        LazyColumn(Modifier.weight(1f).imePadding(),contentPadding=PaddingValues(horizontal=20.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            item {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clickable(enabled=!state.busy,role=Role.Button,onClickLabel=uiText("Choose model folder", "Välj modellmapp")) {
                        downloadAfterFolder=false;folder.launch(state.folder?.let(Uri::parse))
                    }.heightIn(min=56.dp).padding(horizontal=12.dp,vertical=10.dp).semantics { contentDescription=uiText("Model folder", "Modellmapp") },verticalAlignment=Alignment.CenterVertically) {
                        PhotoIcon("folder");Spacer(Modifier.width(12.dp))
                        Text(if(state.folder!=null) {
                            if (state.folderName=="Internal storage" && runCatching { android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(state.folder)).endsWith(':') }.getOrDefault(false))
                                uiText("Internal storage", "Intern lagring")
                            else state.folderName
                        } else uiText("Model folder", "Modellmapp"),style=Body,color=Ink,overflow=TextOverflow.Ellipsis,maxLines=2)
                    }
                    if(state.folder!=null) PhotoIconButton(uiText("Refresh model folder", "Uppdatera modellmappen"),"refresh",!state.busy) { ai.models.refresh() }
                }
            }
            items(state.files,key={ it.uri }) { model ->
                Row(Modifier.fillMaxWidth().background(if(state.selected==model.uri) tint(Sky,.12f) else Color.Transparent,CardShape)
                    .selectable(state.selected==model.uri,!state.busy,Role.RadioButton) { ai.models.select(model) }
                    .heightIn(min=56.dp).padding(horizontal=12.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text(model.name.removeSuffix(".litertlm"),Modifier.weight(1f),style=Body,color=Ink)
                    if(state.selected==model.uri) { Spacer(Modifier.width(8.dp));PhotoIcon("check",SkyDeep) }
                    if(model.name==PhotoModels.DEFAULT_NAME && state.selected==model.uri) PhotoIconButton(uiText("Model source", "Modellkälla"),"external",onClick=openSource)
                }
            }
            item {
                if(state.error!=null) Text(retainedMessage(state.error!!),style=Small,color=Berry,modifier=Modifier.padding(vertical=8.dp))
                if(state.busy) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text(if(state.downloading) uiText("Downloading Gemma 4 E4B…", "Hämtar Gemma 4 E4B…") else uiText("Checking model files…", "Kontrollerar modellfilerna…"),Modifier.weight(1f),style=Small,color=Ink)
                        PhotoIconButton(uiText("Cancel model operation", "Avbryt modellåtgärden"),"close",onClick=ai.models::cancel)
                    }
                    state.progress?.let { LinearProgressIndicator(progress={ it },modifier=Modifier.fillMaxWidth().padding(vertical=10.dp)) }
                } else if(state.files.none { it.name==PhotoModels.DEFAULT_NAME }) {
                    Row(Modifier.fillMaxWidth().clickable(role=Role.Button,onClickLabel=uiText("Download Gemma 4 E4B", "Hämta Gemma 4 E4B")) {
                        if(state.folder==null) { downloadAfterFolder=true;folder.launch(null) } else ai.models.download()
                    }.heightIn(min=64.dp).padding(start=12.dp),verticalAlignment=Alignment.CenterVertically) {
                        PhotoIcon("download");Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) { Text("Gemma 4 E4B",style=Body,color=Ink);Text(uiText("3.25 GB", "3,25 GB"),style=Small,color=Quiet) }
                        PhotoIconButton(uiText("Model source", "Modellkälla"),"external",onClick=openSource)
                    }
                }
                linkError?.let { Text(it,style=Small,color=Berry) }
            }
            item(key="photo-prompt") {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clickable(role=Role.Button,onClickLabel=if(promptOpen) uiText("Collapse prompt", "Dölj instruktionen") else uiText("Edit photo prompt", "Redigera fotoinstruktion")) {
                        promptOpen=!promptOpen
                    }.heightIn(min=48.dp).padding(horizontal=12.dp).semantics {
                        contentDescription=uiText("Photo prompt", "Fotoinstruktion");stateDescription=if(promptOpen) uiText("Expanded", "Utökad") else uiText("Collapsed", "Minimerad")
                    },verticalAlignment=Alignment.CenterVertically) {
                        Text(uiText("Prompt", "Instruktion"),Modifier.weight(1f),style=Body,color=Ink)
                        PhotoIcon(if(promptOpen) "collapse" else "expand")
                    }
                    if(prompt!=defaultPhotoPrompt) PhotoIconButton(uiText("Restore app default prompt", "Återställ standardinstruktionen"),"refresh",onClick=ai::restoreDefaultPrompt)
                }
                if(promptOpen) {
                    BasicTextField(prompt,ai::editPrompt,Modifier.fillMaxWidth().clip(ChipShape).background(Mist)
                        .semantics { contentDescription=uiText("Photo extraction prompt", "Instruktion för fototolkning") },
                        textStyle=Body.copy(color=Ink),cursorBrush=SolidColor(SkyDeep),minLines=5,maxLines=10,
                        keyboardOptions=KeyboardOptions(capitalization=KeyboardCapitalization.Sentences),
                        decorationBox={ inner -> Box(Modifier.padding(12.dp)) { inner() } })
                    Text(if(prompt.isBlank()) uiText("Enter a prompt or restore app default.", "Ange en instruktion eller återställ standardinstruktionen.") else uiText("Calendar email, date and time zone are added automatically.", "Kalenderns e-postadress, datum och tidszon läggs till automatiskt."),
                        style=Small,color=if(prompt.isBlank()) Berry else Quiet,modifier=Modifier.padding(horizontal=12.dp,vertical=8.dp))
                }
            }
            item(key = "app-language") {
                HorizontalDivider(color = Quiet.copy(alpha = .15f))
                LanguageSetting()
            }
        }
    }
}

@Composable internal fun PhotoReadPanel(ai: PhotoEventModel,sources: List<Source>,settings: ()->Unit) {
    val state by ai.state.collectAsStateWithLifecycle()
    if(state.status.isBlank() && state.error==null && state.photo==null) return
    Column(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=4.dp)) {
        PhotoWithContext(ai,state.photo) {
            Column(Modifier.weight(1f)) {
                state.error?.let { Text(retainedMessage(it),style=Small,color=Berry) }
                if(state.error==null && state.status.isNotBlank()) Text(retainedMessage(state.status),style=Small,color=Ink)
            }
            if(state.preparing || state.reading) {
                CircularProgressIndicator(Modifier.padding(horizontal=8.dp).size(20.dp),strokeWidth=2.dp)
                PhotoIconButton(uiText("Cancel reading photo", "Avbryt fototolkning"),"close",onClick=ai::stop)
            } else {
                if(state.modelAccessProblem) PhotoIconButton(uiText("Choose image model", "Välj bildmodell"),"settings",onClick=settings)
                else if(state.photo!=null) PhotoIconButton(uiText("Read photo", "Läs foto"),"refresh") { ai.retry(sources) }
                PhotoIconButton(uiText("Discard photo", "Ta bort foto"),"close",onClick=ai::discardPhoto)
            }
        }
    }
}

@Composable internal fun PhotoReviewHeader(ai: PhotoEventModel,event: EventDraft) {
    Column(Modifier.fillMaxWidth().padding(start=14.dp,end=14.dp,top=12.dp,bottom=4.dp)) {
        PhotoWithContext(ai,event.photo) {
            Text(uiText("Review photo", "Granska foto"),Modifier.weight(1f),style=Small.copy(fontWeight=FontWeight.SemiBold),color=Ink)
        }
        // Required fields already explain their next action in the inline editor. Keep the
        // source's other uncertainties here, rather than repeating the same missing time twice.
        val warnings=event.photoWarnings.lines().filterNot {
            it.startsWith("Choose the appointment date") ||
            it.startsWith("Choose the appointment start time") ||
            it.startsWith("The letter did not give an end time")
        }
        warnings.filter(String::isNotBlank).forEach { Text(photoWarningLabel(it),style=Small,color=Quiet,modifier=Modifier.padding(top=4.dp)) }
    }
}

/** Enlarge the letter below its context so checking it never squeezes the event or recovery action. */
@Composable private fun PhotoWithContext(ai: PhotoEventModel,name: String?,content: @Composable RowScope.()->Unit) {
    var expanded by rememberSaveable(name) { mutableStateOf(false) }
    val bitmap=remember(name) { name?.let(ai::photoFile)?.let { BitmapFactory.decodeFile(it.path) } }
    // Compose may retain a display list during disposal. Let the bitmap follow
    // the image's lifetime rather than recycling pixels still queued for drawing.
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            if(bitmap!=null) Image(bitmap.asImageBitmap(),if(expanded) uiText("Collapse source photo", "Förminska originalfotot") else uiText("Expand source photo", "Förstora originalfotot"),
                Modifier.padding(end=12.dp).size(56.dp).clickable(role=Role.Button,onClickLabel=if(expanded) uiText("Collapse source photo", "Förminska originalfotot") else uiText("Expand source photo", "Förstora originalfotot")) { expanded=!expanded },contentScale=ContentScale.Fit)
            content()
        }
        if(expanded && bitmap!=null) Image(bitmap.asImageBitmap(),uiText("Collapse source photo", "Förminska originalfotot"),
            Modifier.padding(top=8.dp).fillMaxWidth().heightIn(max=360.dp).clickable(role=Role.Button,onClickLabel=uiText("Collapse source photo", "Förminska originalfotot")) { expanded=false },contentScale=ContentScale.Fit)
    }
}
