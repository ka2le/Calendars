package dev.kalle.calendars
import android.content.Context
import android.util.AtomicFile
import androidx.compose.runtime.*
import java.io.File
class Store(context:Context){
 private val file=AtomicFile(File(context.filesDir,"calendar.json"));private var unreadable=false
 var error by mutableStateOf<String?>(null);private set
 var book by mutableStateOf(load());private set
 private fun load():Book=try{if(file.baseFile.exists()||File(file.baseFile.path+".bak").exists())Codec.decode(file.openRead().bufferedReader().use{it.readText()})else Book()}catch(e:Exception){unreadable=true;error="Calendar data could not be opened. The original is kept. ${e.message}";Book()}
 fun retry(){if(unreadable){unreadable=false;error=null;book=load()}else change{it}}
 fun change(f:(Book)->Book){if(unreadable){error="Calendar data is unreadable. Retry opening before editing.";return};try{val next=f(book);book=next;val out=file.startWrite();try{out.write(Codec.encode(next).toByteArray());file.finishWrite(out)}catch(t:Throwable){file.failWrite(out);throw t};book=next;error=null}catch(e:Exception){error="Could not save calendar: ${e.message}"}}
 fun edit(e:EventDraft){change{b->if(e.source=="local"&&e.providerId==null&&!e.reviewRequired)b.copy(local=if(b.local.any{it.id==e.id})b.local.map{if(it.id==e.id)e else it}else b.local+e,drafts=b.drafts.filterNot{it.id==e.id})else b.copy(local=b.local.filterNot{it.id==e.id},drafts=if(b.drafts.any{it.id==e.id})b.drafts.map{if(it.id==e.id)e else it}else b.drafts+e)}}
}
