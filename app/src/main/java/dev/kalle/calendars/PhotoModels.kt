package dev.kalle.calendars

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract as Docs
import android.provider.OpenableColumns
import android.system.Os
import android.system.OsConstants
import com.google.ai.edge.litertlm.BackendType
import com.google.ai.edge.litertlm.Modality
import com.google.ai.edge.litertlm.ModelInfo
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.io.DataInputStream
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

internal data class PhotoModelFile(val uri: String, val name: String)
internal data class PhotoModelSettings(val folder: String?=null, val folderName: String="Model folder", val files: List<PhotoModelFile> = emptyList(),
    val selected: String?=null, val busy: Boolean=false, val downloading: Boolean=false, val progress: Float?=null, val error: String?=null) {
    val model get() = files.firstOrNull { it.uri==selected }
}
internal data class PhotoModelInfo(val text: Set<BackendType>, val vision: Set<BackendType>, val tokens: Int, val thinking: Boolean, val mtp: Boolean)

/** An authorized model descriptor stays open; actual native reads get independent fresh descriptors. No weight copies. */
internal class PhotoModelAccess private constructor(val file: File, private val descriptor: ParcelFileDescriptor): Closeable {
    override fun close() { NativeModelFiles.forget(file.path); file.delete(); descriptor.close() }
    companion object {
        fun open(context: Context, model: PhotoModelFile): PhotoModelAccess {
            val uri=Uri.parse(model.uri)
            val descriptor=checkNotNull(context.contentResolver.openFileDescriptor(uri,"r")) { "This model is unavailable. Choose its file or allow its folder again." }
            val link=File(File(context.cacheDir,"model-access").apply { mkdirs() },"${UUID.randomUUID()}.litertlm")
            try {
                check(descriptor.statSize>=8) { "The model is incomplete. Choose a complete .litertlm file." }
                Os.lseek(descriptor.fileDescriptor,0,OsConstants.SEEK_SET)
                Os.symlink("/proc/self/fd/${descriptor.fd}",link.path)
                NativeModelFiles.register(link.path,context,uri)
                NativeModelFiles.prepare("liblitertlm_jni.so")
                return PhotoModelAccess(link,descriptor)
            } catch(t: Throwable) { NativeModelFiles.forget(link.path); link.delete(); descriptor.close(); throw t }
        }
        fun inspect(context: Context, model: PhotoModelFile): PhotoModelInfo {
            context.contentResolver.openInputStream(Uri.parse(model.uri))?.use { input ->
                val magic=ByteArray(8); DataInputStream(input).readFully(magic)
                require(magic.decodeToString()=="LITERTLM") { "Choose a LiteRT-LM image model (.litertlm), such as Gemma 4 E4B." }
            } ?: error("Cannot open this model. Choose its file again.")
            return open(context,model).use { access -> ModelInfo.from(access.file.path).use { info ->
                require(info is ModelInfo.Llm) { "Choose a LiteRT-LM language model." }
                val supported=setOf(BackendType.CPU,BackendType.GPU)
                val text=info.supportedBackends(Modality.TEXT).toSet().intersect(supported)
                val vision=if(info.inputModalities().vision) info.supportedBackends(Modality.VISION).toSet().intersect(supported) else emptySet()
                require(text.isNotEmpty() && vision.isNotEmpty()) { "This bundle cannot read images with this app. Choose an image-capable CPU/GPU LiteRT model." }
                PhotoModelInfo(text,vision,(info.maxContextTokens().takeIf { it>0 } ?: 4096).coerceAtMost(4096),info.supportsThinking(),info.hasSpeculativeDecodingSupport())
            } }
        }
    }
}

internal class PhotoModels(private val context: Context, private val scope: CoroutineScope) {
    private val prefs=context.getSharedPreferences("photo-models",0)
    private val resolver=context.contentResolver
    private val mutable=MutableStateFlow(restore())
    val state=mutable.asStateFlow()
    private var work: Job?=null
    private var call: okhttp3.Call?=null
    private val client=OkHttpClient.Builder().connectTimeout(30,TimeUnit.SECONDS).readTimeout(60,TimeUnit.SECONDS).build()
    companion object {
        const val DEFAULT_NAME="gemma-4-E4B-it-qat.litertlm"
        const val DEFAULT_SIZE=3254493296L
        const val DEFAULT_SHA="39628c0b53c5f2ba47e5ef8804f0a796d8b1780e34d2f4c840fd97d7b3b550d9"
        const val MODEL_PAGE="https://huggingface.co/DarrenJiaImbue/gemma-4-E4B-it-qat-litertlm"
        const val DEFAULT_URL="$MODEL_PAGE/resolve/a9c6beea02917b453bd60045cb6ee23e14d91535/$DEFAULT_NAME"
    }
    private fun restore(): PhotoModelSettings = runCatching {
        val saved=JSONArray(prefs.getString("files","[]"))
        PhotoModelSettings(prefs.getString("folder",null),prefs.getString("folderName","Model folder")!!,
            List(saved.length()) { i -> saved.getJSONObject(i).let { PhotoModelFile(it.getString("uri"),it.getString("name")) } },prefs.getString("selected",null))
    }.getOrDefault(PhotoModelSettings())
    private fun save(value: PhotoModelSettings) {
        check(prefs.edit().putString("folder",value.folder).putString("folderName",value.folderName).putString("selected",value.selected)
            .putString("files",JSONArray(value.files.map { JSONObject().put("uri",it.uri).put("name",it.name) }).toString()).commit()) { "Could not retain model access." }
        mutable.value=value
    }
    fun select(model: PhotoModelFile)=launch {
        PhotoModelAccess.inspect(context,model)
        currentCoroutineContext().ensureActive()
        save(state.value.copy(selected=model.uri,error=null))
    }
    private fun root(tree: Uri)=Docs.buildDocumentUriUsingTree(tree,Docs.getTreeDocumentId(tree))
    private data class Entry(val uri: Uri,val name: String,val directory: Boolean)
    private fun children(directory: Uri): List<Entry> = resolver.query(Docs.buildChildDocumentsUriUsingTree(directory,Docs.getDocumentId(directory)),
        arrayOf(Docs.Document.COLUMN_DOCUMENT_ID,Docs.Document.COLUMN_DISPLAY_NAME,Docs.Document.COLUMN_MIME_TYPE),null,null,null)?.use { cursor ->
        buildList { while(cursor.moveToNext()) add(Entry(Docs.buildDocumentUriUsingTree(directory,cursor.getString(0)),cursor.getString(1),cursor.getString(2)==Docs.Document.MIME_TYPE_DIR)) }
    } ?: error("Cannot read the model folder. Allow it again.")
    private suspend fun scan(tree: Uri): List<PhotoModelFile> {
        val found=mutableListOf<PhotoModelFile>(); var visited=0
        suspend fun visit(directory: Uri,depth: Int) {
            currentCoroutineContext().ensureActive()
            require(++visited<=200) { "This folder is too large to scan. Choose the folder containing your models." }
            for(entry in children(directory)) {
                currentCoroutineContext().ensureActive()
                if(entry.directory && depth<3 && !entry.name.startsWith('.')) visit(entry.uri,depth+1)
                else if(!entry.directory && entry.name.endsWith(".litertlm",true)) found+=PhotoModelFile(entry.uri.toString(),entry.name)
            }
        }
        visit(root(tree),0)
        return found.distinctBy { it.uri }.sortedBy { it.name.lowercase() }
    }
    fun chooseFolder(tree: Uri, downloadAfter: Boolean=false) = launch {
        require(tree.authority=="com.android.externalstorage.documents") { "Choose a model folder on this phone or SD card." }
        resolver.takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        val files=scan(tree)
        currentCoroutineContext().ensureActive()
        val previous=state.value
        save(previous.copy(folder=tree.toString(),folderName=Docs.getTreeDocumentId(tree).substringAfter(':').ifBlank { "Internal storage" },
            files=(files+previous.files.filter { it.uri==previous.selected }).distinctBy { it.uri },error=null))
        if(downloadAfter) downloadInto(tree)
    }
    fun refresh()=launch {
        val tree=Uri.parse(checkNotNull(state.value.folder) { "Allow a model folder first." })
        val found=scan(tree)
        currentCoroutineContext().ensureActive()
        save(state.value.copy(files=(found+state.value.files.filter { it.uri==state.value.selected }).distinctBy { it.uri },error=null))
    }
    fun import(uri: Uri)=launch {
        val name=resolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { if(it.moveToFirst()) it.getString(0) else null } ?: "Image model.litertlm"
        if(!Docs.isTreeUri(uri)) resolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val model=PhotoModelFile(uri.toString(),name)
        PhotoModelAccess.inspect(context,model) // Metadata only: selecting a file never initializes an engine.
        currentCoroutineContext().ensureActive()
        save(state.value.copy(files=(state.value.files.filterNot { it.uri==model.uri }+model).sortedBy { it.name },selected=model.uri,error=null))
    }
    fun download()=launch { downloadInto(Uri.parse(checkNotNull(state.value.folder) { "Allow a model folder first." })) }
    private fun pending(uri: Uri,add: Boolean) {
        val values=prefs.getStringSet("partials",emptySet()).orEmpty().toMutableSet()
        if(add) values.add(uri.toString()) else values.remove(uri.toString())
        check(prefs.edit().putStringSet("partials",values).commit())
    }
    private suspend fun verify(input: java.io.InputStream,output: java.io.OutputStream?=null) {
        val digest=MessageDigest.getInstance("SHA-256");val buffer=ByteArray(256*1024);var total=0L;var last=0L
        while(true) {
            currentCoroutineContext().ensureActive();val n=input.read(buffer);if(n<0) break
            total+=n;require(total<=DEFAULT_SIZE) { "The model download has an unexpected size." }
            digest.update(buffer,0,n);output?.write(buffer,0,n)
            val now=android.os.SystemClock.elapsedRealtime()
            if(now-last>250 || total==DEFAULT_SIZE) { mutable.update { it.copy(progress=total.toFloat()/DEFAULT_SIZE) };last=now }
        }
        check(total==DEFAULT_SIZE && digest.digest().joinToString("") { "%02x".format(it) }==DEFAULT_SHA) { "The model is incomplete or failed verification. Download it again." }
    }
    private suspend fun downloadInto(tree: Uri) {
        mutable.update { it.copy(downloading=true,progress=0f) }
        for(saved in prefs.getStringSet("partials",emptySet()).orEmpty().toSet()) {
            currentCoroutineContext().ensureActive()
            val uri=Uri.parse(saved)
            val name=runCatching { resolver.query(uri,arrayOf(Docs.Document.COLUMN_DISPLAY_NAME),null,null,null)?.use { if(it.moveToFirst()) it.getString(0) else null } }.getOrNull()
            // A process may have stopped after rename. Keep a completed shared model.
            if(name!=null && !name.endsWith(".partial")) pending(uri,false)
            else if(runCatching { Docs.deleteDocument(resolver,uri) }.getOrDefault(false)) pending(uri,false)
        }
        val existing=children(root(tree)).firstOrNull { it.name==DEFAULT_NAME && !it.directory }
        var document=existing?.uri ?: checkNotNull(Docs.createDocument(resolver,root(tree),"application/octet-stream",".calendars-${UUID.randomUUID()}.partial"))
        val created=existing==null;var complete=false
        if(created) pending(document,true)
        try {
            if(existing!=null) resolver.openInputStream(document)!!.use { verify(it) }
            else {
                val request=client.newCall(Request.Builder().url(DEFAULT_URL).build()).also { call=it }
                request.execute().use { response ->
                    check(response.isSuccessful) { (if (AppLanguage.swedish) "Det gick inte att hämta Gemma (HTTP ${response.code}). Öppna modellkällan för att kontrollera åtkomsten och försök sedan igen." else "Gemma download failed (HTTP ${response.code}). Open the model source to check access, then retry.") }
                    val body=checkNotNull(response.body)
                    require(body.contentLength()<0 || body.contentLength()==DEFAULT_SIZE) { "Unexpected model download size." }
                    body.byteStream().use { input -> resolver.openOutputStream(document,"w")!!.use { output -> verify(input,output) } }
                }
                resolver.openInputStream(document)!!.use { verify(it) }
                currentCoroutineContext().ensureActive()
                val old=document
                document=checkNotNull(Docs.renameDocument(resolver,document,DEFAULT_NAME)) { "Cannot finish the downloaded model." }
                complete=true
                pending(old,false)
            }
            val model=PhotoModelFile(document.toString(),DEFAULT_NAME)
            PhotoModelAccess.inspect(context,model)
            currentCoroutineContext().ensureActive()
            save(state.value.copy(files=(state.value.files.filterNot { it.uri==model.uri }+model).sortedBy { it.name },selected=model.uri,error=null))
            complete=true
        } finally {
            if(created && (complete || runCatching { Docs.deleteDocument(resolver,document) }.getOrDefault(false))) pending(document,false)
        }
    }
    private fun launch(block: suspend ()->Unit) {
        if(state.value.busy) return
        mutable.update { it.copy(busy=true,error=null) }
        work=scope.launch(Dispatchers.IO) {
            try { block() }
            catch(e: CancellationException) { throw e }
            catch(e: Exception) { mutable.update { it.copy(error=e.message ?: "Model access failed.") } }
            catch(e: LinkageError) { mutable.update { it.copy(error=(if (AppLanguage.swedish) "Bildmodellen kan inte köras på den här enheten. ${e.message}" else "The image-model runtime is unavailable on this device. ${e.message}")) } }
            finally { call=null;mutable.update { it.copy(busy=false,downloading=false,progress=null) } }
        }
    }
    fun cancel() { work?.cancel();call?.cancel() }
}
