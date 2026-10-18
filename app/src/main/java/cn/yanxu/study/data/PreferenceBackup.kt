package cn.yanxu.study.data

import androidx.datastore.preferences.core.*
import cn.yanxu.study.ui.settings
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.flow.first

suspend fun Repository.exportPreferences():String = JsonObject().apply {
    val prefs=context.settings.data.first()
    add("settings",JsonObject().apply{prefs.asMap().forEach{(key,value)->add(key.name,gson.toJsonTree(value))}})
    add("motivation",JsonObject().apply{context.getSharedPreferences("motivation-history",0).all.forEach{(key,value)->add(key,gson.toJsonTree(if(value is Set<*>)value.sortedBy{it.toString()} else value))}})
}.toString()

fun Repository.validatePreferences(text:String) {
    val root=JsonParser.parseString(text).asJsonObject
    require(root.keySet()==setOf("settings","motivation")){"备份偏好格式不正确"}
    require(root.getAsJsonObject("settings").entrySet().all{(_,v)->v.isJsonPrimitive}){"设置格式不正确"}
    val settings=root.getAsJsonObject("settings")
    settings.entrySet().forEach{(key,value)->
        val v=value.asJsonPrimitive
        when(key){
            "theme"->require(v.isString && v.asString in setOf("system","light","dark")){"主题设置不正确"}
            "reminders","roastNotifications",cn.yanxu.study.ui.TaskRolloverWorker.KEY->require(v.isBoolean){"$key 必须为开关值"}
            "rolloverMinute","reminderHour"->require(v.isNumber && v.asBigDecimal.stripTrailingZeros().scale()<=0 && v.asInt in (if(key=="rolloverMinute")0..420 else 0..23)){"$key 时间设置不正确"}
            else->require(v.isBoolean || v.isString || (v.isNumber && v.asBigDecimal.stripTrailingZeros().scale()<=0 && v.asBigDecimal>=java.math.BigDecimal(Int.MIN_VALUE) && v.asBigDecimal<=java.math.BigDecimal(Int.MAX_VALUE))){"不兼容的设置类型：$key"}
        }
    }
    require(root.getAsJsonObject("motivation").entrySet().all{(_,v)->v.isJsonPrimitive || (v.isJsonArray && v.asJsonArray.all{it.isJsonPrimitive && it.asJsonPrimitive.isString})}){"文案历史格式不正确"}
    root.getAsJsonObject("motivation").entrySet().forEach{(key,v)->
        if(key=="notification-asked")require(v.isJsonPrimitive && v.asJsonPrimitive.isBoolean){"通知授权记录格式不正确"}
        else require(v.isJsonArray || (v.isJsonPrimitive && v.asJsonPrimitive.isString)){"文案历史类型不正确"}
    }
}

suspend fun Repository.restorePreferences(text:String) {
    validatePreferences(text)
    val root=JsonParser.parseString(text).asJsonObject
    context.settings.edit{prefs->
        prefs.clear()
        root.getAsJsonObject("settings").entrySet().forEach{(key,value)->
            val v=value.asJsonPrimitive
            when {v.isBoolean->prefs[booleanPreferencesKey(key)]=v.asBoolean;v.isNumber->prefs[intPreferencesKey(key)]=v.asInt;else->prefs[stringPreferencesKey(key)]=v.asString}
        }
    }
    val editor=context.getSharedPreferences("motivation-history",0).edit().clear()
    root.getAsJsonObject("motivation").entrySet().forEach{(key,v)->if(v.isJsonArray)editor.putStringSet(key,v.asJsonArray.map{it.asString}.toSet()) else if(v.asJsonPrimitive.isBoolean)editor.putBoolean(key,v.asBoolean) else editor.putString(key,v.asString)}
    check(editor.commit()){"无法写入文案历史，请检查设备存储空间"}
}
