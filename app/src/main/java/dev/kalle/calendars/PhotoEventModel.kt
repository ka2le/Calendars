package dev.kalle.calendars

import android.app.Application
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.ai.edge.litertlm.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlin.math.roundToInt

internal data class PhotoReadState(val status: String="",val preparing: Boolean=false,val reading: Boolean=false,
    val photo: String?=null,val error: String?=null,val modelAccessProblem: Boolean=false)
private class PhotoPreparationFailure(cause: Throwable): IllegalStateException(cause.message,cause)

/** Activity-retained owner. Restoring settings or opening Calendar never initializes an engine. */
internal class PhotoEventModel(application: Application): AndroidViewModel(application) {
    private val context=application.applicationContext
    val models=PhotoModels(context,viewModelScope)
    private val prefs=context.getSharedPreferences("photo-import",0)
    private val promptPrefs=context.getSharedPreferences("photo-prompt",0)
    private val mutablePrompt=MutableStateFlow(promptPrefs.getString("instructions",null) ?: defaultPhotoPrompt)
    val prompt=mutablePrompt.asStateFlow()
    private val mutable=MutableStateFlow(PhotoReadState(photo=prefs.getString("photo",null)))
    val state=mutable.asStateFlow()
    private val mutableResult=MutableStateFlow<EventDraft?>(null)
    val result=mutableResult.asStateFlow()
    private val gate=Mutex()
    private var engine: Engine?=null
    private var seed: Conversation?=null
    private var access: PhotoModelAccess?=null
    private var loadedKey: String?=null
    private var warm: Deferred<Unit>?=null
    private var read: Job?=null
    private var lease: Job?=null
    private var picking=false
    private var target=prefs.getString("source","local") ?: "local"
    private var targetEmail=prefs.getString("calendar-email",null)
    private var modelKey=models.state.value.selected
    private val activeLock=Any()
    private var active: Conversation?=null
    val photosDirectory get()=File(context.filesDir,"photo-drafts").apply { mkdirs() }

    fun photoFile(name: String): File? = name.takeIf { it==File(it).name && it.endsWith(".jpg") }?.let { File(photosDirectory,it).takeIf(File::isFile) }
    fun editPrompt(value: String) {
        if(value==mutablePrompt.value) return
        val edit=promptPrefs.edit()
        if(value==defaultPhotoPrompt) edit.remove("instructions") else edit.putString("instructions",value)
        edit.apply()
        mutablePrompt.value=value
    }
    fun restoreDefaultPrompt()=editPrompt(defaultPhotoPrompt)

    fun beginSelection(source: String, calendarEmail: String?): Boolean {
        if(state.value.reading) return false
        if(prompt.value.isBlank()) {
            mutable.update { it.copy(error="Enter a photo prompt or restore app default.",modelAccessProblem=true) }
            return false
        }
        if(models.state.value.model==null) {
            mutable.update { it.copy(error="Choose an image model.",modelAccessProblem=true) }
            return false
        }
        target=source;targetEmail=calendarEmail
        prefs.edit().putString("source",source).putString("calendar-email",calendarEmail).apply();picking=true
        lease?.cancel()
        val selected=models.state.value.model!!
        warm?.cancel()
        mutable.update { it.copy(preparing=true,error=null,modelAccessProblem=false,status="Preparing image model…") }
        warm=viewModelScope.async(Dispatchers.IO) {
            try {
                gate.withLock { prepare(selected) }
                currentCoroutineContext().ensureActive()
                mutable.update { it.copy(preparing=false,status=if(it.reading) it.status else "Image model ready") }
            } catch(e: CancellationException) { throw e }
            catch(t: Throwable) { failure(t,true);throw t }
        }
        // A dismissed/external picker must not hold several GB indefinitely.
        lease=viewModelScope.launch { delay(120_000);if(picking) { picking=false;stop() } }
        return true
    }
    fun pickerCancelled() { picking=false;lease?.cancel();stop() }
    fun cameraFailed(detail: String) { pickerCancelled();mutable.update { it.copy(error=(if (AppLanguage.swedish) "Det gick inte att öppna kameran. $detail" else "Camera could not open. $detail"),modelAccessProblem=false) } }
    fun imagePicked(uri: Uri) {
        picking=false;lease?.cancel()
        read?.cancel()
        mutable.update { it.copy(reading=true,error=null,status="Opening photo…") }
        read=viewModelScope.launch(Dispatchers.IO) {
            try {
                val previous=state.value.photo
                val file=copyImage(uri)
                prefs.edit().putString("photo",file.name).commit()
                mutable.update { it.copy(photo=file.name) }
                if(previous!=null && previous!=file.name) photoFile(previous)?.delete()
                readPhoto(file)
            } catch(e: CancellationException) { throw e }
            catch(t: Throwable) { failure(t,false) }
            finally { mutable.update { it.copy(reading=false,preparing=false) };release() }
        }
    }
    fun retry(sources: List<Source>) {
        if(state.value.reading) return
        val file=state.value.photo?.let(::photoFile) ?: return
        // Also resolve context for photos retained before account hints were introduced.
        targetEmail=photoCalendarEmail(target,sources)
        prefs.edit().putString("calendar-email",targetEmail).apply()
        mutable.update { it.copy(reading=true,error=null,modelAccessProblem=false,status="Preparing image model…") }
        read=viewModelScope.launch(Dispatchers.IO) {
            try { readPhoto(file) }
            catch(e: CancellationException) { throw e }
            catch(t: Throwable) { failure(t,false) }
            finally { mutable.update { it.copy(reading=false,preparing=false) };release() }
        }
    }
    private suspend fun readPhoto(file: File) {
        val selected=checkNotNull(models.state.value.model) { "Choose an image model." }
        gate.withLock {
            currentCoroutineContext().ensureActive()
            prepare(selected)
            currentCoroutineContext().ensureActive()
            mutable.update { it.copy(preparing=false,status="Reading appointment details…") }
            // This is a single extraction, so consume the prepared conversation itself.
            // A second KV cache and asynchronous callback lifetime serve no purpose here.
            val conversation=checkNotNull(seed)
            synchronized(activeLock) { active=conversation }
            try {
                currentCoroutineContext().ensureActive()
                // Runs on IO. Cancellation signals the native call; cleanup only runs
                // after it returns, never while a callback is still using the handle.
                val response=conversation.sendMessage(Message.user(Contents.of(listOf(Content.ImageBytes(file.readBytes()),
                    Content.Text("Extract the appointment in this image using the required event JSON schema.")))))
                currentCoroutineContext().ensureActive()
                val raw=response.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
                require(raw.length<=32_000) { uiText("The model reply is too long. Try reading this photo again.", "Modellens svar är för långt. Försök läsa fotot igen.") }
                File(photosDirectory,"${file.name}.reply.txt").writeText(raw)
                val draft=PhotoEventJson.parse(raw,target,ZoneId.systemDefault().id,file.name)
                currentCoroutineContext().ensureActive()
                mutableResult.value=draft
                mutable.update { it.copy(status="",error=null) }
            } finally { synchronized(activeLock) { active=null } }
        }
    }
    @OptIn(ExperimentalApi::class)
    private fun prepare(model: PhotoModelFile) {
        val savedPrompt=prompt.value
        if(savedPrompt.isBlank()) throw PhotoPreparationFailure(IllegalStateException("Enter a photo prompt or restore app default."))
        val instructions=photoEventInstructions(LocalDate.now(),ZoneId.systemDefault().id,targetEmail,savedPrompt)
        val key=model.uri+"|"+instructions
        if(loadedKey==key && seed!=null) return
        unload()
        try {
            val info=PhotoModelAccess.inspect(context,model)
            access=PhotoModelAccess.open(context,model)
            fun backend(available: Set<BackendType>)=if(BackendType.GPU in available) Backend.GPU() else Backend.CPU(threadCount=4)
            val cache=File(context.cacheDir,"photo-engine").apply { mkdirs() }
            val candidate=Engine(EngineConfig(modelPath=checkNotNull(access).file.path,backend=backend(info.text),visionBackend=backend(info.vision),
                maxNumTokens=info.tokens,maxNumImages=1,cacheDir=cache.path,
                speculativeDecodingConfig=SpeculativeDecodingConfig(mode=if(info.mtp) SpeculativeDecodingMode.ON else SpeculativeDecodingMode.OFF)))
            // Engine.close() is only valid after successful initialization.
            candidate.initialize()
            engine=candidate
            seed=checkNotNull(engine).createConversation(ConversationConfig(systemInstruction=Contents.of(listOf(Content.Text(instructions))),
                prefillPrefaceOnInit=true,automaticToolCalling=false,maxOutputToken=1024,
                thinkingConfig=if(info.thinking) ThinkingConfig(enableThinking=false) else null))
            loadedKey=key
        } catch(t: Throwable) { unload();throw PhotoPreparationFailure(t) }
    }
    private suspend fun copyImage(uri: Uri): File {
        currentCoroutineContext().ensureActive()
        val bitmap=ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver,uri)) { decoder,info,_ ->
            val scale=minOf(1.0,2048.0/maxOf(info.size.width,info.size.height))
            decoder.setTargetSize((info.size.width*scale).roundToInt().coerceAtLeast(1),(info.size.height*scale).roundToInt().coerceAtLeast(1))
            decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val opaque=if(bitmap.hasAlpha()) Bitmap.createBitmap(bitmap.width,bitmap.height,Bitmap.Config.ARGB_8888).also {
            android.graphics.Canvas(it).apply { drawColor(android.graphics.Color.WHITE);drawBitmap(bitmap,0f,0f,null) }
        } else bitmap
        val file=File(photosDirectory,"${UUID.randomUUID()}.jpg")
        try {
            currentCoroutineContext().ensureActive()
            file.outputStream().use { check(opaque.compress(Bitmap.CompressFormat.JPEG,94,it)) { uiText("Cannot prepare this image.", "Det går inte att förbereda bilden.") } }
            if(uri.authority=="${context.packageName}.photos") context.contentResolver.delete(uri,null,null)
            return file
        } catch(t: Throwable) { file.delete();throw t } finally { if(opaque!==bitmap) opaque.recycle();bitmap.recycle() }
    }
    fun acknowledge() {
        prefs.edit().remove("photo").apply()
        mutableResult.value=null;mutable.value=PhotoReadState()
    }
    fun discardPhoto() {
        val photo=state.value.photo;stop();photo?.let { photoFile(it)?.delete();File(photosDirectory,"$it.reply.txt").delete() };acknowledge()
    }
    fun modelChanged() {
        val next=models.state.value.selected
        if(next!=modelKey) { modelKey=next;stop();mutable.update { it.copy(error=null,modelAccessProblem=false) } }
    }
    fun stop() {
        warm?.cancel();read?.cancel();lease?.cancel();cancelActive();picking=false
        mutable.update { it.copy(preparing=false,reading=false,status="") }
        viewModelScope.launch { release() }
    }
    fun stopped() { if(!picking) stop() }
    private suspend fun release()=withContext(NonCancellable+Dispatchers.IO) { gate.withLock { unload() } }
    private fun unload() {
        loadedKey=null
        // Detach first, and attempt every release even if one native close fails.
        val conversation=seed;seed=null
        val initialized=engine;engine=null
        val modelAccess=access;access=null
        closePhotoResources(conversation,initialized,modelAccess)?.let { Log.e("PhotoEvent","Image model cleanup failed",it) }
    }
    private fun cancelActive()=synchronized(activeLock) {
        runCatching { active?.cancelProcess() }.onFailure { Log.e("PhotoEvent","Image model cancellation failed",it) }
        Unit
    }
    private fun failure(t: Throwable, modelStage: Boolean) {
        Log.e("PhotoEvent",if(modelStage) "Image model preparation failed" else "Photo extraction failed",t)
        val preparing=modelStage || t is PhotoPreparationFailure
        val cause=if(t is PhotoPreparationFailure) t.cause ?: t else t
        val access=preparing && (cause is SecurityException || cause is java.io.FileNotFoundException || cause.message.orEmpty().contains("Choose",true) || cause.message.orEmpty().contains("prompt",true))
        mutable.update { it.copy(preparing=false,status="",modelAccessProblem=access,
            error=when {
                cause is LinkageError -> (if (AppLanguage.swedish) "Bildmodellen kan inte köras på den här enheten. ${cause.message?.let(::retainedMessage)}" else "The image-model runtime is unavailable on this device. ${cause.message}")
                preparing -> (if (AppLanguage.swedish) "Det gick inte att förbereda bildmodellen. ${cause.message?.let(::retainedMessage)}" else "Image model could not prepare. ${cause.message}")
                else -> (if (AppLanguage.swedish) "Det gick inte att läsa fotot. ${cause.message?.let(::retainedMessage)}" else "Photo could not be read. ${cause.message}")
            }) }
    }
    override fun onCleared() {
        models.cancel();cancelActive()
        CoroutineScope(Dispatchers.IO).launch { release() }
        super.onCleared()
    }
}
