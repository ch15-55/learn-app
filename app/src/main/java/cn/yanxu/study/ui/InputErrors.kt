package cn.yanxu.study.ui

fun inputError(error:Throwable):String {
    val causes=generateSequence(error){it.cause}.take(8).toList()
    return when {
        causes.any{it is java.time.format.DateTimeParseException}->"日期或时间格式不正确，请使用YYYY-MM-DD或HH:mm"
        causes.any{it is NumberFormatException}->"数字格式不正确，请检查分钟、分数及题号"
        causes.any{it is com.google.gson.JsonParseException}->"文件内容或字段格式不正确，请重新选择有效的计划或备份文件"
        causes.any{it is java.io.IOException}->"无法读写文件，请检查文件是否存在、访问权限和设备剩余空间"
        else->error.message?.takeIf{message->message.length<=250 && message.any{it in '\u4e00'..'\u9fff'} && !message.contains("java.")} ?: "输入内容无效，请检查必填项、数值范围和文件格式"
    }
}
