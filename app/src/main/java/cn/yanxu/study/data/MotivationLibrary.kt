package cn.yanxu.study.data

import android.content.Context

enum class Voice(val asset:String,val label:String) { ENCOURAGEMENT("encouragement.txt","鼓励"), ROAST("roasts.txt","狠话") }
data class MotivationLine(val text:String,val remaining:Int)

/** Text itself is the stable identity, so inserting new lines never replays old ones. */
class MotivationLibrary(context:Context,historyName:String="motivation-history") {
    private val prefs=context.getSharedPreferences(historyName,Context.MODE_PRIVATE)
    private val banks=Voice.entries.associateWith{voice->context.assets.open(voice.asset).bufferedReader().useLines{lines->lines.map{it.trim()}.filter{it.isNotEmpty()}.toList().also{require(it.size==it.toSet().size)}}}
    fun size(voice:Voice)=banks.getValue(voice).size
    fun current(voice:Voice):MotivationLine?=synchronized(lock) {
        val last=prefs.getString("last-${voice.name}",null)
        if(last==null)next(voice) else MotivationLine(last,remaining(voice).size)
    }
    fun next(voice:Voice):MotivationLine?=synchronized(lock) {
        val left=remaining(voice)
        if(left.isEmpty())return@synchronized null
        val text=left.random()
        val seen=prefs.getStringSet(voice.name,emptySet()).orEmpty().toMutableSet().apply{add(text)}
        check(prefs.edit().putStringSet(voice.name,seen).putString("last-${voice.name}",text).commit()){"文案记录保存失败，请重试"}
        MotivationLine(text,left.size-1)
    }
    private fun remaining(voice:Voice)=banks.getValue(voice).filterNot{it in prefs.getStringSet(voice.name,emptySet()).orEmpty()}
    companion object { private val lock=Any() }
}
