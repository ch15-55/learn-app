package cn.yanxu.study.ui

import android.util.Base64
import com.google.gson.Gson
import androidx.compose.runtime.saveable.Saver

/** Small navigation drafts/IDs only; files and image bytes stay in their original storage. */
internal fun entryArgs(value:Any):String=Base64.encodeToString(Gson().toJson(value).toByteArray(Charsets.UTF_8),Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
internal fun <T> readEntryArgs(raw:String?,type:Class<T>):T?=raw?.let{runCatching{Gson().fromJson(String(Base64.decode(it,Base64.URL_SAFE or Base64.NO_WRAP),Charsets.UTF_8),type)}.getOrNull()}
internal fun <T:Any> entryListSaver(type:Class<Array<T>>)=Saver<List<T>,String>(save={entryArgs(it)},restore={readEntryArgs(it,type)?.toList()})

internal data class EntryReply(val key:String,val value:String)
internal data class NodePickerArgs(val initial:List<String>,val replyKey:String)
internal data class FinishEntryArgs(val accuracy:Int,val independence:Int,val waiver:String,val mode:String)
internal data class SplitEntryArgs(val taskId:String,val roles:List<cn.yanxu.study.data.ImageRole>,val base:Int,val personal:Int,val errors:List<String>,val method:String,val correction:String)
internal data class CourseFixArgs(val index:Int,val course:cn.yanxu.study.engine.ParsedCourse)
