package cn.yanxu.study.data

/** C06：按时间倒序读取统一操作记录；只展示真实发生过的操作。 */
fun StudySnapshot.operations(): List<OperationEntry> =
    record<List<OperationEntry>>("operation-log").orEmpty().sortedByDescending { it.at }
