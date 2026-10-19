package cn.yanxu.study.engine

import cn.yanxu.study.data.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * F08：课表导入的解析与校验。
 *
 * 首批明确支持：
 * 1. 标准 .ics 日历里的单次/每周重复课程（含单双周、UNTIL/COUNT、BYDAY、地点）；
 * 2. 一行一门课的常见中文文本（星期、节次或 HH:mm、周次、单双周）；
 * 3. 用户主动发起、经 AI 提取后的结构化课程（同一套校验，AI 不能绕过）。
 *
 * 不声称任意截图/PDF/教务系统都能无误识别；缺学期首周、节次时间、冲突和单双周
 * 都会在预览里指出来，确认后才应用。
 */
data class ParsedCourse(
    val name: String,
    val dayOfWeek: Int,
    val startMinute: Int,
    val endMinute: Int,
    val firstWeek: Int = 1,
    val lastWeek: Int = 20,
    val parity: Int = 0,
    val exactDate: String = "",
    val location: String = "",
    val category: String = "大学课程",
    val raw: String = ""
) {
    val validTime get() = startMinute in 0..1439 && endMinute in 1..1440 && startMinute < endMinute
    fun label() = "周${dayOfWeek} ${clock(startMinute)}–${clock(endMinute)} · " +
        if (exactDate.isNotBlank()) exactDate else "第${firstWeek}–${lastWeek}周" + listOf("", "（单）", "（双）")[parity.coerceIn(0, 2)]
}

private fun clock(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)

data class TimetableParse(
    val courses: List<ParsedCourse> = emptyList(),
    val format: String = "",
    val warnings: List<String> = emptyList(),
    val unsupported: List<String> = emptyList(),
    val missing: List<String> = emptyList()
) {
    val ok get() = courses.isNotEmpty()
}

object TimetableParser {
    private val dayNames = mapOf(
        "一" to 1, "二" to 2, "三" to 3, "四" to 4, "五" to 5, "六" to 6, "日" to 7, "天" to 7,
        "1" to 1, "2" to 2, "3" to 3, "4" to 4, "5" to 5, "6" to 6, "7" to 7
    )

    fun isIcs(text: String) = text.contains("BEGIN:VCALENDAR", ignoreCase = true) || text.contains("BEGIN:VEVENT", ignoreCase = true)

    fun parse(text: String, semesterStart: LocalDate, periods: List<PeriodTime>? = null): TimetableParse {
        val clean = text.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (clean.isEmpty()) return TimetableParse(missing = listOf("没有可解析的课表文本"))
        return if (isIcs(clean)) parseIcs(clean, semesterStart) else parseLines(clean, semesterStart, periods)
    }

    // ---- ICS ----

    private data class IcsProperty(val name: String, val params: Map<String, String>, val value: String)

    private data class IcsMoment(val date: LocalDate, val time: LocalTime?, val zoned: java.time.ZonedDateTime)

    private data class IcsEvent(
        val name: String,
        val location: String,
        val start: IcsMoment,
        val end: IcsMoment,
        val startMinute: Int,
        val endMinute: Int,
        val rule: Map<String, String>,
        val exDates: List<IcsMoment>
    )

    private fun parseProperties(block: String): List<IcsProperty> = block.lineSequence().mapNotNull { rawLine ->
        val line = rawLine.trim()
        if (line.isBlank() || line.startsWith("BEGIN:") || line.startsWith("END:")) return@mapNotNull null
        val colon = line.indexOf(':')
        if (colon <= 0) return@mapNotNull null
        val left = line.substring(0, colon)
        val value = line.substring(colon + 1).trim()
        val parts = left.split(';')
        val name = parts.first().trim().uppercase()
        val params = parts.drop(1).mapNotNull { part ->
            val eq = part.indexOf('=')
            if (eq <= 0) null else part.substring(0, eq).trim().uppercase() to part.substring(eq + 1).trim().removeSurrounding("\"")
        }.toMap()
        IcsProperty(name, params, value)
    }.toList()

    private fun parseIcsMoment(prop: IcsProperty, userZone: java.time.ZoneId): IcsMoment? {
        val value = prop.value.trim()
        if (value.contains(';') || value.contains(',')) return null
        if (prop.params["VALUE"]?.uppercase() == "DATE" || !value.contains('T')) {
            // 全天事件没有可靠的上课时段；明确拒绝，不猜。
            return null
        }
        val match = Regex("^(\\d{4})(\\d{2})(\\d{2})T(\\d{2})(\\d{2})(\\d{2})?(Z)?$").find(value) ?: return null
        val g = match.groupValues
        val date = runCatching { LocalDate.of(g[1].toInt(), g[2].toInt(), g[3].toInt()) }.getOrNull() ?: return null
        val time = runCatching { LocalTime.of(g[4].toInt(), g[5].toInt()) }.getOrNull() ?: return null
        val utc = g[7] == "Z"
        val zone = when {
            utc -> java.time.ZoneOffset.UTC
            prop.params["TZID"].isNullOrBlank() -> userZone
            else -> runCatching { java.time.ZoneId.of(prop.params.getValue("TZID")) }.getOrNull() ?: return null
        }
        val zoned = java.time.ZonedDateTime.of(date, time, zone).withZoneSameInstant(userZone)
        return IcsMoment(zoned.toLocalDate(), zoned.toLocalTime(), zoned)
    }

    fun parseIcs(text: String, semesterStart: LocalDate): TimetableParse {
        val unfolded = text.replace("\r\n", "\n").replace("\n ", "").replace("\n\t", "")
        val blocks = Regex("BEGIN:VEVENT(.*?)END:VEVENT", RegexOption.DOT_MATCHES_ALL).findAll(unfolded).map { it.groupValues[1] }.toList()
        if (blocks.isEmpty()) return TimetableParse(format = "ics", missing = listOf("日历里没有 VEVENT 事件"))
        val userZone = java.time.ZoneId.systemDefault()
        val courses = mutableListOf<ParsedCourse>()
        val warnings = mutableListOf<String>()
        val unsupported = mutableListOf<String>()
        blocks.forEach { block ->
            val props = parseProperties(block)
            val byName = props.groupBy { it.name }
            val name = byName["SUMMARY"]?.firstOrNull()?.value.orEmpty().ifBlank { "未命名课程" }
            val location = byName["LOCATION"]?.firstOrNull()?.value.orEmpty()
            val startProp = byName["DTSTART"]?.firstOrNull() ?: run { unsupported += "「$name」缺少开始时间"; return@forEach }
            if (startProp.params["VALUE"]?.uppercase() == "DATE" || !startProp.value.contains('T')) {
                unsupported += "「$name」是全天事件，不能当作上课时段"
                return@forEach
            }
            val endProp = byName["DTEND"]?.firstOrNull() ?: run {
                unsupported += "「$name」缺少结束时间（DURATION 写法暂不支持）"
                return@forEach
            }
            val start = parseIcsMoment(startProp, userZone) ?: run { unsupported += "「$name」开始时间/时区格式不支持"; return@forEach }
            val end = parseIcsMoment(endProp, userZone) ?: run { unsupported += "「$name」结束时间/时区格式不支持"; return@forEach }
            if (start.date != end.date) {
                unsupported += "「$name」跨日 ${start.date}→${end.date}（约 ${java.time.Duration.between(start.zoned, end.zoned).toMinutes()} 分钟）暂不支持，未压缩成同日课时"
                return@forEach
            }
            val startMinute = start.time!!.hour * 60 + start.time.minute
            val endMinute = end.time!!.hour * 60 + end.time.minute
            if (startMinute >= endMinute) {
                unsupported += "「$name」结束时间不晚于开始时间"
                return@forEach
            }
            val rrule = byName["RRULE"]?.firstOrNull()?.value.orEmpty()
            val rule = rrule.split(';').mapNotNull { part ->
                val kv = part.split('=', limit = 2)
                if (kv.size == 2) kv[0].trim().uppercase() to kv[1].trim() else null
            }.toMap()
            if (rrule.isBlank()) {
                courses += ParsedCourse(
                    name, start.date.dayOfWeek.value, startMinute, endMinute,
                    weekOf(start.date, semesterStart), weekOf(start.date, semesterStart),
                    exactDate = start.date.toString(), location = location, category = "大学课程 · ICS", raw = "ICS 单次事件"
                )
                return@forEach
            }
            if (rule["FREQ"]?.uppercase() != "WEEKLY") {
                unsupported += "「$name」的重复规则 ${rule["FREQ"] ?: "未知"} 暂不支持，只支持每周重复"
                return@forEach
            }
            if (rule.keys.any { it in setOf("BYSETPOS", "BYMONTH", "BYMONTHDAY", "BYYEARDAY", "BYWEEKNO", "BYSECOND", "BYMINUTE", "BYHOUR") }) {
                unsupported += "「$name」使用了暂不支持的重复限定（${rule.keys.filter { it.startsWith("BY") }.joinToString("、")}）"
                return@forEach
            }
            val interval = rule["INTERVAL"]?.toIntOrNull() ?: 1
            if (interval !in 1..2) {
                unsupported += "「$name」的重复间隔 $interval 周暂不支持，只支持每周/隔周"
                return@forEach
            }
            val byDayRaw = rule["BYDAY"]
            val byDay = byDayRaw?.split(',')?.mapNotNull { byDayToValue(it) }?.distinct().orEmpty()
                .ifEmpty { listOf(start.date.dayOfWeek.value) }
            if (byDayRaw != null && byDay.isEmpty()) {
                unsupported += "「$name」的 BYDAY 写法暂不支持"
                return@forEach
            }
            val count = rule["COUNT"]?.toIntOrNull()
            if (rule["COUNT"] != null && (count == null || count !in 1..400)) {
                unsupported += "「$name」的 COUNT 不是 1–400 的整数"
                return@forEach
            }
            val until = byName["UNTIL"]?.firstOrNull()?.let { parseIcsMoment(it, userZone) }
                ?: rule["UNTIL"]?.let { raw ->
                    val clean = raw.trim()
                    if (Regex("^\\d{8}$").matches(clean)) {
                        runCatching {
                            val date = LocalDate.of(clean.substring(0, 4).toInt(), clean.substring(4, 6).toInt(), clean.substring(6, 8).toInt())
                            val zoned = date.atTime(23, 59).atZone(userZone)
                            IcsMoment(zoned.toLocalDate(), zoned.toLocalTime(), zoned)
                        }.getOrNull()
                    } else {
                        parseIcsMoment(IcsProperty("UNTIL", emptyMap(), clean), userZone)
                    }
                }
            if (rule["UNTIL"] != null && until == null) {
                unsupported += "「$name」的 UNTIL 时间格式不支持"
                return@forEach
            }
            val exDates = byName["EXDATE"].orEmpty().flatMap { prop ->
                prop.value.split(',').mapNotNull { raw -> parseIcsMoment(prop.copy(value = raw.trim()), userZone) }
            }
            if (byDay.size > 1) warnings += "「$name」的重复规则同时包含多天，已按发生次数展开，请核对周次"
            val event = IcsEvent(name, location, start, end, startMinute, endMinute, rule, exDates)
            expandWeekly(event, semesterStart, userZone, byDay, interval, count, until, courses, unsupported, warnings)
        }
        return TimetableParse(
            courses = dedupe(courses),
            format = "ics",
            warnings = warnings.distinct(),
            unsupported = unsupported.distinct(),
            missing = if (courses.isEmpty()) listOf("没有解析出可用的课程时段") else emptyList()
        )
    }

    private fun expandWeekly(
        event: IcsEvent,
        semesterStart: LocalDate,
        userZone: java.time.ZoneId,
        byDay: List<Int>,
        interval: Int,
        count: Int?,
        until: IcsMoment?,
        courses: MutableList<ParsedCourse>,
        unsupported: MutableList<String>,
        warnings: MutableList<String>
    ) {
        val firstDate = event.start.date
        val weekMonday = firstDate.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        val occurrences = mutableListOf<LocalDate>()
        val limit = count ?: 400
        var week = 0
        while (occurrences.size < limit && week <= 400) {
            val monday = weekMonday.plusWeeks(week.toLong())
            byDay.sorted().forEach { day ->
                if (occurrences.size >= limit) return@forEach
                val date = monday.plusDays((day - 1).toLong())
                if (date.isBefore(firstDate)) return@forEach
                if (interval == 2 && ((weekOf(date, semesterStart) - weekOf(firstDate, semesterStart)) % 2) != 0) return@forEach
                val zoned = java.time.ZonedDateTime.of(date, event.start.time, userZone)
                if (until != null && zoned.isAfter(until.zoned)) return@forEach
                if (count == null && until == null && week >= 20) return@forEach
                occurrences += date
            }
            week++
            if (count == null && until == null && week > 20) break
        }
        val excluded = event.exDates.map { it.date }.toSet()
        val kept = occurrences.filterNot { it in excluded }.distinct()
        if (kept.isEmpty()) {
            unsupported += "「${event.name}」的重复日期被 EXDATE 全部排除，未安排上课时段"
            return
        }
        if (occurrences.size >= 400) warnings += "「${event.name}」重复次数达到展开上限 400，请核对"
        kept.groupBy { it.dayOfWeek.value }.forEach { (day, dates) ->
            val weeks = dates.map { weekOf(it, semesterStart) }.distinct().sorted()
            var startWeek = weeks.first()
            var previous = startWeek
            weeks.drop(1).forEach { current ->
                val step = if (interval == 2) 2 else 1
                if (current != previous + step) {
                    courses += icsCourse(event, day, startWeek, previous, interval, semesterStart, dates.first())
                    startWeek = current
                }
                previous = current
            }
            courses += icsCourse(event, day, startWeek, previous, interval, semesterStart, dates.first())
        }
    }

    private fun icsCourse(
        event: IcsEvent,
        day: Int,
        firstWeek: Int,
        lastWeek: Int,
        interval: Int,
        semesterStart: LocalDate,
        exact: LocalDate
    ): ParsedCourse {
        val parity = if (interval == 2) (if (firstWeek % 2 == 1) 1 else 2) else 0
        return ParsedCourse(
            event.name, day, event.startMinute, event.endMinute, firstWeek, lastWeek, parity,
            location = event.location, category = "大学课程 · ICS",
            raw = "ICS 每周重复（按发生次数展开）"
        )
    }

    private fun byDayToValue(raw: String): Int? {
        val code = raw.trim().uppercase()
        if (code.length < 2) return null
        return when (code.takeLast(2)) {
            "MO" -> 1; "TU" -> 2; "WE" -> 3; "TH" -> 4; "FR" -> 5; "SA" -> 6; "SU" -> 7
            else -> null
        }
    }

    private fun weekOf(date: LocalDate, semesterStart: LocalDate): Int =
        (ChronoUnit.DAYS.between(semesterStart, date) / 7).toInt() + 1

    // ---- 中文文本 ----
    fun parseLines(text: String, semesterStart: LocalDate, periods: List<PeriodTime>?): TimetableParse {
        val courses = mutableListOf<ParsedCourse>()
        val warnings = mutableListOf<String>()
        val unsupported = mutableListOf<String>()
        text.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.forEachIndexed { index, line ->
            val day = dayOf(line)
            if (day == null) {
                if (index == 0 && (line.contains("课表") || line.contains("学期"))) return@forEachIndexed
                warnings += "第${index + 1}行没有星级/星期：$line"
                return@forEachIndexed
            }
            val time = timeRange(line)
            val period = periodRange(line)
            val minutes = when {
                time != null -> time
                period != null && periods != null -> {
                    val first = periods.getOrNull(period.first - 1)
                    val last = periods.getOrNull(period.second - 1)
                    if (first == null || last == null) null else first.start to last.end
                }
                else -> null
            }
            if (minutes == null) {
                warnings += "第${index + 1}行缺少可用时间（节次表也未提供）：$line"
                return@forEachIndexed
            }
            val weeks = weekRanges(line)
            val parity = when {
                line.contains("单周") || line.contains("(单)") || line.contains("（单）") -> 1
                line.contains("双周") || line.contains("(双)") || line.contains("（双）") -> 2
                else -> 0
            }
            val name = courseName(line, day, time, period).ifBlank { "未命名课程" }
            val first = weeks?.first ?: 1
            val last = weeks?.second ?: 20
            courses += ParsedCourse(
                name = name, dayOfWeek = day, startMinute = minutes.first, endMinute = minutes.second,
                firstWeek = first, lastWeek = last, parity = parity,
                location = location(line), category = "大学课程 · 导入", raw = line
            )
            if (weeks == null) warnings += "「$name」没有周次，先按第1–20周；确认时可改"
        }
        return TimetableParse(
            courses = dedupe(courses),
            format = "文本",
            warnings = warnings.distinct(),
            unsupported = unsupported,
            missing = if (courses.isEmpty()) listOf("没有解析出课程。可改用 ICS 文件，或按“课程名 周一 第1-2节 1-16周”每行一门。") else emptyList()
        )
    }

    private fun dayOf(line: String): Int? {
        val match = Regex("(?:周|星期|礼拜)([一二三四五六日天1-7])").find(line) ?: return null
        return dayNames[match.groupValues[1]]
    }

    private fun timeRange(line: String): Pair<Int, Int>? {
        val match = Regex("(\\d{1,2})[:：](\\d{2})\\s*[-–~至]\\s*(\\d{1,2})[:：](\\d{2})").find(line) ?: return null
        val g = match.groupValues
        val start = g[1].toInt() * 60 + g[2].toInt()
        val end = g[3].toInt() * 60 + g[4].toInt()
        return if (start in 0..1439 && end in 1..1440 && start < end) start to end else null
    }

    private fun periodRange(line: String): Pair<Int, Int>? {
        val match = Regex("第?\\s*(\\d{1,2})\\s*[-–~、]\\s*(\\d{1,2})\\s*节").find(line) ?: return null
        val first = match.groupValues[1].toInt()
        val last = match.groupValues[2].toInt()
        return if (first in 1..20 && last in first..20) first to last else null
    }

    private fun weekRanges(line: String): Pair<Int, Int>? {
        val match = Regex("第?\\s*(\\d{1,2})\\s*[-–~]\\s*(\\d{1,2})\\s*周").find(line) ?: return null
        val first = match.groupValues[1].toInt()
        val last = match.groupValues[2].toInt()
        return if (first in 1..60 && last in first..60) first to last else null
    }

    private fun courseName(line: String, day: Int, time: Pair<Int, Int>?, period: Pair<Int, Int>?): String {
        var cut = line
        listOfNotNull(
            Regex("(?:周|星期|礼拜)[一二三四五六日天1-7]").find(line)?.range,
            Regex("(\\d{1,2})[:：](\\d{2})\\s*[-–~至]\\s*(\\d{1,2})[:：](\\d{2})").find(line)?.range,
            Regex("第?\\s*\\d{1,2}\\s*[-–~、]\\s*\\d{1,2}\\s*节").find(line)?.range,
            Regex("第?\\s*\\d{1,2}\\s*[-–~]\\s*\\d{1,2}\\s*周").find(line)?.range,
            Regex("(?:单周|双周|每周|\\(单\\)|（单）|\\(双\\)|（双）)").find(line)?.range
        ).sortedByDescending { it.first }.forEach { range ->
            cut = cut.removeRange(range.first.coerceAtMost(cut.length), range.last.plus(1).coerceAtMost(cut.length))
        }
        return cut.replace(Regex("\\s{2,}"), " ").trim().trim('·', '-', '–', '|', '，', ',')
    }

    private fun location(line: String): String {
        val match = Regex("(?:@|地点[:：]?|教室[:：]?|教\\d|实验楼|楼|室)\\s*([A-Za-z0-9一二三四五六七八九十\\-楼室栋座号]{2,20})").find(line)
        return match?.value?.trim().orEmpty()
    }

    private fun dedupe(courses: List<ParsedCourse>): List<ParsedCourse> =
        courses.distinctBy { listOf(it.name, it.dayOfWeek, it.startMinute, it.endMinute, it.firstWeek, it.lastWeek, it.parity, it.exactDate).joinToString("|") }

    private fun clock(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)
}

data class TimetableIssue(val level: String, val message: String)

/** 应用前必须通过的规则检查；返回 blocking 时不能写入。 */
fun validateTimetable(courses: List<ParsedCourse>, semesterStart: LocalDate, periods: List<PeriodTime>?): List<TimetableIssue> {
    val issues = mutableListOf<TimetableIssue>()
    if (semesterStart.dayOfWeek.value != 1) issues += TimetableIssue("blocking", "学期第1周必须从星期一开始，当前是 ${semesterStart.dayOfWeek}。")
    if (courses.isEmpty()) issues += TimetableIssue("blocking", "没有可应用的课程。")
    if (courses.size > 200) issues += TimetableIssue("blocking", "一次导入超过 200 条课程，请先拆分学期。")
    courses.forEach { c ->
        if (c.name.isBlank()) issues += TimetableIssue("blocking", "有一条课程没有名称。")
        if (c.dayOfWeek !in 1..7) issues += TimetableIssue("blocking", "「${c.name}」的星期不在 1–7。")
        if (!c.validTime) issues += TimetableIssue("blocking", "「${c.name}」的上课时间无效。")
        if (c.firstWeek !in 1..60 || c.lastWeek !in c.firstWeek..60) issues += TimetableIssue("blocking", "「${c.name}」的周次范围无效。")
        if (c.parity !in 0..2) issues += TimetableIssue("blocking", "「${c.name}」的单双周标记无效。")
        if (c.exactDate.isNotBlank()) {
            val date = runCatching { LocalDate.parse(c.exactDate) }.getOrNull()
            if (date == null) issues += TimetableIssue("blocking", "「${c.name}」的单次日期格式无效。")
            else if (date.dayOfWeek.value != c.dayOfWeek) issues += TimetableIssue("blocking", "「${c.name}」的单次日期与星期不一致。")
        }
        if (c.endMinute - c.startMinute < 15) issues += TimetableIssue("warn", "「${c.name}」一节课不足 15 分钟，请核对。")
    }
    if (periods == null) issues += TimetableIssue("warn", "没有学校节次时间表；本次只按每行写明的时间排课。")
    // 同一天同一周次的重叠课程：真实冲突，不自动挪开。
    val sorted = courses.sortedWith(compareBy({ it.dayOfWeek }, { it.startMinute }))
    for (i in sorted.indices) for (j in i + 1 until sorted.size) {
        val a = sorted[i]; val b = sorted[j]
        if (a.dayOfWeek != b.dayOfWeek) break
        if (a.startMinute >= b.endMinute) continue
        if (b.startMinute >= a.endMinute) continue
        val weeksOverlap = a.firstWeek <= b.lastWeek && b.firstWeek <= a.lastWeek
        val parityOverlap = a.parity == 0 || b.parity == 0 || a.parity == b.parity
        val dateOverlap = a.exactDate.isBlank() || b.exactDate.isBlank() || a.exactDate == b.exactDate
        if (weeksOverlap && parityOverlap && dateOverlap) {
            issues += TimetableIssue("blocking", "「${a.name}」与「${b.name}」在周${a.dayOfWeek}时间重叠，请先修正。")
        }
    }
    val byDay = courses.groupBy { it.dayOfWeek }
    byDay.forEach { (day, list) ->
        val minutes = list.sumOf { it.endMinute - it.startMinute }
        if (minutes > 12 * 60) issues += TimetableIssue("warn", "周$day 课程合计超过 12 小时，学习窗口可能不足。")
    }
    return issues
}

data class TimetablePreview(
    val imported: List<ParsedCourse>,
    val replaced: Int,
    val keptManual: Int,
    val affectedTasks: Int,
    val weeklyMinutes: Map<Int, Int>,
    val weekRange: IntRange,
    val issues: List<TimetableIssue>
) {
    val blocking get() = issues.filter { it.level == "blocking" }
    val canApply get() = blocking.isEmpty()
    fun summary(): String = buildString {
        appendLine("将写入 ${imported.size} 条课程，替换 $replaced 条旧个人/导入课程，保留 $keptManual 条手动安排。")
        appendLine("周次范围 ${weekRange.first}–${weekRange.last}；每天课程分钟：" + weeklyMinutes.toSortedMap().entries.joinToString("，") { "周${it.key} ${it.value}" })
        appendLine("涉及未来未开始任务 $affectedTasks 项，应用后只重排这些未来安排，已完成/进行中的记录不动。")
        if (issues.isEmpty()) append("没有发现阻塞问题。")
        else issues.forEach { appendLine("${if (it.level == "blocking") "需修正" else "提示"}：${it.message}") }
    }
}

fun StudySnapshot.previewTimetable(
    imported: List<ParsedCourse>,
    semesterStart: LocalDate,
    periods: List<PeriodTime>?,
    today: LocalDate = LocalDate.now()
): TimetablePreview {
    val old = courses.filter { it.id.startsWith("import:") || it.id.startsWith("personal:") }
    val kept = courses.size - old.size
    val issues = validateTimetable(imported, semesterStart, periods).toMutableList()
    // 新课程与已有未来安排的冲突只提示数量；应用时由规则排程挪到真实空闲时段。
    val affected = tasks.count { t ->
        t.date >= today.toString() && t.status == "未开始" && !t.finished() && !hasWork(t) &&
            assignments.any { a ->
                a.taskId == t.id && imported.any { c ->
                    Planner.courseApplies(
                        CourseSchedule("preview", c.name, c.dayOfWeek, c.startMinute, c.endMinute, c.firstWeek, c.lastWeek, c.parity, c.exactDate),
                        LocalDate.parse(t.date), semesterStart
                    ) && a.startMinute < c.endMinute + Planner.COURSE_BUFFER && a.endMinute > c.startMinute - Planner.COURSE_BUFFER
                }
            }
    }
    val weekly = imported.groupBy { it.dayOfWeek }.mapValues { (_, list) -> list.sumOf { it.endMinute - it.startMinute } }
    val weeks = if (imported.isEmpty()) 0..0 else imported.minOf { it.firstWeek }..imported.maxOf { it.lastWeek }
    return TimetablePreview(imported, old.size, kept, affected, weekly, weeks, issues)
}
