package com.qingyou.swpu.data.model

import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/** 考试信息记录。 */
data class ExamRecord(
    val kcmc: String,   // 课程名称
    val ksmc: String,   // 考试名称
    val kssj: String,   // 考试时间
    val kkxy: String,   // 开课学院
    val xqmc: String,   // 校区
    val jxlmc: String,  // 楼号
    val cdlbmc: String, // 场地类别
    val cdmc: String,   // 场地名称
    val zwh: String,    // 座位号
) {
    companion object {
        fun fromJson(json: JSONObject): ExamRecord = ExamRecord(
            kcmc = json.optString("kcmc"),
            ksmc = json.optString("ksmc"),
            kssj = json.optString("kssj"),
            kkxy = json.optString("kkxy"),
            xqmc = json.optString("xqmc").ifEmpty { json.optString("cdxqmc") },
            jxlmc = json.optString("jxlmc"),
            cdlbmc = json.optString("cdlbmc"),
            cdmc = json.optString("cdmc"),
            zwh = json.optString("zwh"),
        )
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("kcmc", kcmc); put("ksmc", ksmc); put("kssj", kssj)
        put("kkxy", kkxy); put("xqmc", xqmc); put("jxlmc", jxlmc)
        put("cdlbmc", cdlbmc); put("cdmc", cdmc); put("zwh", zwh)
    }
}

private val DATE_DASH_RE = Regex("""(\d{4})-(\d{1,2})-(\d{1,2})""")
private val DATE_ZH_RE = Regex("""(\d{4})\s*年\s*(\d{1,2})\s*月\s*(\d{1,2})\s*日""")
private val TIME_RANGE_RE = Regex("""(\d{1,2}):(\d{2})\s*[-—~]\s*(\d{1,2}):(\d{2})""")
private val TIME_SINGLE_RE = Regex("""(\d{1,2}):(\d{2})""")

private fun extractExamDate(kssj: String): LocalDate? {
    val m = DATE_DASH_RE.find(kssj) ?: DATE_ZH_RE.find(kssj) ?: return null
    return try {
        LocalDate.of(
            m.groupValues[1].toInt(),
            m.groupValues[2].toInt(),
            m.groupValues[3].toInt(),
        )
    } catch (_: Exception) {
        null
    }
}

/**
 * 解析考试开始时间（兼容 `yyyy-MM-dd(HH:mm-HH:mm)`、`yyyy年MM月dd日 HH:mm-HH:mm` 及纯日期）。
 * 若仅有日期无具体时间，默认当日 23:59，保证当天考试不会提前被归入已考。
 */
fun parseExamStart(kssj: String): LocalDateTime? {
    val date = extractExamDate(kssj) ?: return null
    val tr = TIME_RANGE_RE.find(kssj)
    val ts = if (tr == null) TIME_SINGLE_RE.find(kssj) else null
    val hour = tr?.groupValues?.get(1)?.toIntOrNull()
        ?: ts?.groupValues?.get(1)?.toIntOrNull()
        ?: 23
    val minute = tr?.groupValues?.get(2)?.toIntOrNull()
        ?: ts?.groupValues?.get(2)?.toIntOrNull()
        ?: 59
    return runCatching { date.atTime(hour, minute) }.getOrNull()
}

/**
 * 解析考试结束时间（用于结合手机当前日期时间准确判定是否已考）。
 * 有 `HH:mm-HH:mm` 取结束时间；仅开始时间则按 +2 小时估算；仅日期则取当日 23:59。
 */
fun parseExamEnd(kssj: String): LocalDateTime? {
    val date = extractExamDate(kssj) ?: return null
    val tr = TIME_RANGE_RE.find(kssj)
    if (tr != null) {
        val endH = tr.groupValues[3].toIntOrNull() ?: 23
        val endM = tr.groupValues[4].toIntOrNull() ?: 59
        return runCatching { date.atTime(endH, endM) }.getOrNull()
    }
    val ts = TIME_SINGLE_RE.find(kssj)
    if (ts != null) {
        val startH = ts.groupValues[1].toIntOrNull() ?: 23
        val startM = ts.groupValues[2].toIntOrNull() ?: 59
        return runCatching { date.atTime(startH, startM).plusHours(2) }.getOrNull()
    }
    return date.atTime(23, 59)
}

/** 考试倒计时文案：剩余 X 天/小时/分钟；已过（负值）返回 null 表示不显示。 */
fun examCountdownText(
    start: LocalDateTime,
    now: LocalDateTime = LocalDateTime.now(ZoneId.systemDefault()),
): String? {
    val seconds = java.time.Duration.between(now, start).seconds
    if (seconds > 0) {
        val days = seconds / 86400
        val hours = seconds / 3600
        val minutes = seconds / 60
        return when {
            days > 0 -> "剩余 $days 天"
            hours > 0 -> "剩余 $hours 小时"
            else -> "剩余 $minutes 分钟"
        }
    }
    return null
}

/** 归一化为 ISO 日期 `yyyy-MM-dd`（供月历日期分组匹配使用）。 */
fun formatExamDate(kssj: String): String =
    extractExamDate(kssj)?.toString() ?: kssj

/** 统一考试显示格式为 `yyyy年MM月dd日 HH:mm-HH:mm`（无具体时刻时显示 `yyyy年MM月dd日`）。 */
fun formatExamDisplayTime(kssj: String): String {
    val date = extractExamDate(kssj) ?: return kssj
    val dateStr = String.format(
        Locale.US,
        "%04d年%02d月%02d日",
        date.year,
        date.monthValue,
        date.dayOfMonth,
    )
    val tr = TIME_RANGE_RE.find(kssj)
    if (tr != null) {
        val sh = tr.groupValues[1].toIntOrNull() ?: 0
        val sm = tr.groupValues[2].toIntOrNull() ?: 0
        val eh = tr.groupValues[3].toIntOrNull() ?: 0
        val em = tr.groupValues[4].toIntOrNull() ?: 0
        return String.format(Locale.US, "%s %02d:%02d-%02d:%02d", dateStr, sh, sm, eh, em)
    }
    val ts = TIME_SINGLE_RE.find(kssj)
    if (ts != null) {
        val sh = ts.groupValues[1].toIntOrNull() ?: 0
        val sm = ts.groupValues[2].toIntOrNull() ?: 0
        return String.format(Locale.US, "%s %02d:%02d", dateStr, sh, sm)
    }
    return dateStr
}
