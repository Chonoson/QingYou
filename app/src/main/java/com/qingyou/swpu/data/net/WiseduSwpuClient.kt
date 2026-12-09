package com.qingyou.swpu.data.net

import com.qingyou.swpu.data.model.Course
import com.qingyou.swpu.data.model.ExamRecord
import com.qingyou.swpu.data.model.FreeClassroom
import com.qingyou.swpu.data.model.FreeClassroomQuery
import com.qingyou.swpu.data.model.GradeRecord
import com.qingyou.swpu.data.model.OfficialGpa
import com.qingyou.swpu.data.model.ScheduleResult
import com.qingyou.swpu.data.model.Semester
import com.qingyou.swpu.data.model.WeekDates
import com.qingyou.swpu.data.model.parseWeeks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * 西南石油大学金智教育（Wisedu EMAP）教务客户端。
 *
 * 目标地址：`https://deanservices.swpu.edu.cn`
 *
 * 关键协议细节（实测验证）：
 * 1. 未登录或部分重定向会跳往 `http://deanservices.swpu.edu.cn`（80 端口断连超时），
 *    因此通过拦截器将所有 `http://deanservices.swpu.edu.cn` 请求与跳转 `Location` 强制升级为 HTTPS。
 * 2. 访问子应用接口（`wdkb` 课表、`cjcx` 成绩）前需先访问对应 `*default/index.do` 初始化 `_WEU` Cookie。
 * 3. 会话过期或返回登录 HTML 时抛出 `EduException(..., sessionExpired = true)` 交由 UI 引导重新登录。
 */
class WiseduSwpuClient(
    private val cookieStore: SessionCookieStore,
    private val semesterCache: SemesterCache? = null,
) : EduClient {

    override val baseUrl: String = DEFAULT_BASE_URL

    private val subAppMutex = Mutex()
    private val initializedSubApps = mutableSetOf<String>()

    /** 确保请求始终走 HTTPS，并在网络层把服务端返回的 http:// 跳转改写为 https://（避免被系统明文限制或 80 端口超时拦截）。 */
    private val httpsRequestInterceptor = Interceptor { chain ->
        var req = chain.request()
        if (req.url.host == DEFAULT_HOST && req.url.scheme == "http") {
            req = req.newBuilder()
                .url(req.url.newBuilder().scheme("https").build())
                .build()
        }
        val withHeaders = req.newBuilder()
            .header("User-Agent", BROWSER_UA)
            .header("Referer", "$DEFAULT_BASE_URL/jwapp/sys/homeapp/home/index.html")
            .build()
        chain.proceed(withHeaders)
    }

    private val httpsLocationNetworkInterceptor = Interceptor { chain ->
        val resp = chain.proceed(chain.request())
        val location = resp.header("Location")
        if (location != null && location.startsWith("http://$DEFAULT_HOST")) {
            resp.newBuilder()
                .header("Location", "https://" + location.removePrefix("http://"))
                .build()
        } else {
            resp
        }
    }

    private val http: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieStore)
        .addInterceptor(httpsRequestInterceptor)
        .addNetworkInterceptor(httpsLocationNetworkInterceptor)
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    override suspend fun checkSession(): Boolean = verifySession() == null

    override suspend fun verifySession(): String? = withContext(Dispatchers.IO) {
        if (!cookieStore.hasSession(DEFAULT_HOST)) {
            return@withContext "未读取到教务平台会话 Cookie，请先完成登录"
        }
        val firstErr = tryVerifyEndpoint("/jwapp/sys/homeapp/api/home/currentUser.do") { json ->
            isApiSuccess(json) && json.optJSONObject("datas") != null
        }
        if (firstErr == null) return@withContext null

        // 兜底用学期列表接口验证（部分登录态下 currentUser 返回结构可能不同）
        val secondErr = tryVerifyEndpoint("/jwapp/sys/homeapp/api/home/kb/xnxq.do") { json ->
            isApiSuccess(json) && json.optJSONArray("datas") != null
        }
        if (secondErr == null) null else firstErr
    }

    private fun tryVerifyEndpoint(path: String, valid: (JSONObject) -> Boolean): String? =
        try {
            val json = getJson(path)
            if (valid(json)) null else "教务接口返回异常状态（code=${json.opt("code")}）"
        } catch (e: EduException) {
            e.message ?: "教务会话验证失败"
        } catch (e: Exception) {
            "网络请求异常（${e.javaClass.simpleName}：${e.message ?: "未知错误"}）"
        }

    override suspend fun fetchSemesters(): List<Semester> = withContext(Dispatchers.IO) {
        val json = getJson("/jwapp/sys/homeapp/api/home/kb/xnxq.do")
        ensureApiSuccess(json, "未获取到学期列表")
        val arr = json.optJSONArray("datas") ?: JSONArray()
        val parsed = mutableListOf<Semester>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val code = item.optString("itemCode", "")
            val sem = Semester.fromWiseduCode(code) ?: continue
            if (sem.isStandard) parsed.add(sem)
        }
        val sorted = sortSemesters(parsed)
        if (sorted.isNotEmpty()) {
            runCatching { semesterCache?.saveValidSemesters(sorted) }
            return@withContext sorted
        }
        semesterCache?.loadValidSemesters()?.takeIf { it.isNotEmpty() } ?: emptyList()
    }

    override suspend fun fetchCurrentSemester(): Semester? = withContext(Dispatchers.IO) {
        val json = getJson("/jwapp/sys/homeapp/api/home/currentUser.do")
        if (isApiSuccess(json)) {
            val code = json.optJSONObject("datas")
                ?.optJSONObject("welcomeInfo")
                ?.optString("xnxqdm", "")
                .orEmpty()
            Semester.fromWiseduCode(code)?.let { return@withContext it }
        }
        val xnxq = getJson("/jwapp/sys/homeapp/api/home/kb/xnxq.do")
        val arr = xnxq.optJSONArray("datas") ?: return@withContext null
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optBoolean("selected", false)) {
                Semester.fromWiseduCode(o.optString("itemCode", ""))?.let { return@withContext it }
            }
        }
        null
    }

    override suspend fun fetchWeekDates(semester: Semester): WeekDates? = withContext(Dispatchers.IO) {
        val json = getJson("/jwapp/sys/homeapp/api/home/getTermWeeks.do?termCode=${semester.wiseduCode}")
        if (!isApiSuccess(json)) return@withContext null
        val arr = json.optJSONArray("datas") ?: return@withContext null
        if (arr.length() == 0) return@withContext null

        var week1Obj: JSONObject? = null
        var maxWeek = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val sn = o.optInt("serialNumber", i + 1)
            if (sn == 1) week1Obj = o
            if (sn > maxWeek) maxWeek = sn
        }
        val first = week1Obj ?: arr.optJSONObject(0) ?: return@withContext null
        val startRaw = first.optString("startDate", "").trim()
        val datePart = Regex("""\d{4}-\d{2}-\d{2}""").find(startRaw)?.value ?: return@withContext null
        val week1Monday = runCatching { LocalDate.parse(datePart) }.getOrNull() ?: return@withContext null
        WeekDates(
            week1Monday = week1Monday,
            weekCount = maxWeek.coerceAtLeast(arr.length()).coerceAtLeast(1),
            xnm = semester.xnm,
            xqm = semester.xqm,
        )
    }

    override suspend fun fetchSchedule(semester: Semester): ScheduleResult = withContext(Dispatchers.IO) {
        ensureSubAppSession("wdkb")
        val body = postFormJson(
            "/jwapp/sys/wdkb/modules/xskcb/cxxszhxqkb.do",
            mapOf("XNXQDM" to semester.wiseduCode),
        )
        val rows = body.optJSONObject("datas")
            ?.optJSONObject("cxxszhxqkb")
            ?.optJSONArray("rows")
            ?: throw EduException("课表数据格式异常")

        val courses = mutableListOf<Course>()
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            parseWiseduCourse(row)?.let { courses.add(it) }
        }
        ScheduleResult(
            courses = courses,
            studentName = "",
            semesterLabel = semester.label,
        )
    }

    override suspend fun fetchExams(semester: Semester): List<ExamRecord> = withContext(Dispatchers.IO) {
        val json = getJson("/jwapp/sys/homeapp/api/home/student/exams.do?termCode=${semester.wiseduCode}")
        ensureApiSuccess(json, "获取考试安排失败")
        val arr = json.optJSONArray("datas") ?: return@withContext emptyList()
        val result = mutableListOf<ExamRecord>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val place = cleanText(o.optString("examPlace", ""))
            val campus = if (place.contains("/")) place.substringBefore("/").trim() else ""
            val room = if (place.contains("/")) place.substringAfter("/").trim() else place
            val rawDate = cleanText(o.optString("examDate", ""))
            val dateOnly = Regex("""\d{4}-\d{2}-\d{2}""").find(rawDate)?.value ?: ""
            val zhDate = runCatching {
                val d = LocalDate.parse(dateOnly)
                String.format(java.util.Locale.US, "%04d年%02d月%02d日", d.year, d.monthValue, d.dayOfMonth)
            }.getOrNull() ?: dateOnly
            val start = cleanText(o.optString("startTime", ""))
            val end = cleanText(o.optString("endTime", ""))
            val desc = cleanText(o.optString("examTimeDescription", ""))
            val rawFormatted = when {
                zhDate.isNotEmpty() && start.isNotEmpty() && end.isNotEmpty() ->
                    "$zhDate $start-$end"
                zhDate.isNotEmpty() && start.isNotEmpty() ->
                    "$zhDate $start"
                desc.isNotEmpty() -> desc
                else -> zhDate
            }
            val formattedTime = com.qingyou.swpu.data.model.formatExamDisplayTime(rawFormatted)
            result.add(
                ExamRecord(
                    kcmc = cleanText(o.optString("courseName", "")).ifEmpty { "未知课程" },
                    ksmc = cleanText(o.optString("examType", "")),
                    kssj = formattedTime,
                    kkxy = "",
                    xqmc = campus,
                    jxlmc = "",
                    cdlbmc = "",
                    cdmc = room,
                    zwh = cleanText(o.optString("examSeatNo", "")),
                ),
            )
        }
        result
    }

    override suspend fun fetchGrades(semester: Semester?): List<GradeRecord> = withContext(Dispatchers.IO) {
        try {
            ensureSubAppSession("cjcx")
            val rules = JSONArray().apply {
                if (semester != null) {
                    put(
                        JSONObject().apply {
                            put("name", "XNXQDM")
                            put("value", semester.wiseduCode)
                            put("linkOpt", "and")
                            put("builder", "m_value_equal")
                        },
                    )
                }
                put(
                    JSONObject().apply {
                        put("name", "SFYX")
                        put("value", "1")
                        put("linkOpt", "AND")
                        put("builder", "m_value_equal")
                    },
                )
                put(
                    JSONObject().apply {
                        put("name", "SHOWMAXCJ")
                        put("value", "0")
                        put("linkOpt", "AND")
                        put("builder", "m_value_equal")
                    },
                )
            }
            val json = postFormJson(
                "/jwapp/sys/cjcx/modules/cjcx/xscjcx.do",
                mapOf(
                    "querySetting" to rules.toString(),
                    "*order" to "-XNXQDM,-KCH,-KXH",
                    "pageSize" to "500",
                    "pageNumber" to "1",
                ),
            )
            val rows = json.optJSONObject("datas")
                ?.optJSONObject("xscjcx")
                ?.optJSONArray("rows")
            if (rows != null) {
                val list = mutableListOf<GradeRecord>()
                for (i in 0 until rows.length()) {
                    val o = rows.optJSONObject(i) ?: continue
                    list.add(parseWiseduGrade(o))
                }
                return@withContext list
            }
        } catch (e: EduException) {
            if (e.sessionExpired || e.authFailed) throw e
        } catch (_: Exception) {
            // 降级到 homeapp 成绩卡接口
        }

        // 兜底：homeapp 成绩卡接口（仅支持指定学期）
        if (semester != null) {
            val fallback = getJson("/jwapp/sys/homeapp/api/home/student/scores.do?termCode=${semester.wiseduCode}")
            ensureApiSuccess(fallback, "获取成绩失败")
            val arr = fallback.optJSONArray("datas") ?: return@withContext emptyList()
            val list = mutableListOf<GradeRecord>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list.add(
                    GradeRecord(
                        kch = cleanText(o.optString("courseNo", "")),
                        kcmc = cleanText(o.optString("courseName", "")).ifEmpty { "未知课程" },
                        cj = cleanText(o.optString("score", "")),
                        xf = o.optDouble("credit", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                        jd = "",
                        ksxz = "",
                        kcxzmc = cleanText(o.optString("courseType", "")),
                        cjbz = "",
                        jsxm = "",
                    ),
                )
            }
            return@withContext list
        }
        emptyList()
    }

    override suspend fun fetchOfficialGpa(semesterCode: String): OfficialGpa? = withContext(Dispatchers.IO) {
        try {
            ensureSubAppSession("cjcx")
            val json = postFormJson(
                "/jwapp/sys/cjcx/modules/cjcx/gpacx.do",
                mapOf("XNXQDM" to semesterCode),
            )
            val row = json.optJSONObject("datas")
                ?.optJSONObject("gpacx")
                ?.optJSONArray("rows")
                ?.optJSONObject(0)
                ?: return@withContext null
            val gpa = row.optDouble("GPA", Double.NaN)
            if (gpa.isNaN()) return@withContext null
            val rank = row.optInt("PM", -1).takeIf { it > 0 }
            val requiredGpa = row.optDouble("BXXXGPA", Double.NaN).takeIf { !it.isNaN() }
            OfficialGpa(gpa = gpa, rank = rank, requiredGpa = requiredGpa)
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun fetchFreeClassrooms(query: FreeClassroomQuery): List<FreeClassroom> =
        withContext(Dispatchers.IO) {
            ensureSubAppSession(ClassroomEndpoint.SUB_APP)
            val form = ClassroomEndpoint.formParams(query)
            val json = if (ClassroomEndpoint.USE_POST) {
                postFormJson(ClassroomEndpoint.QUERY_PATH, form)
            } else {
                val qs = form.entries.joinToString("&") { (k, v) ->
                    "$k=${URLEncoder.encode(v, "UTF-8")}"
                }
                getJson("${ClassroomEndpoint.QUERY_PATH}?$qs")
            }
            ensureApiSuccess(json, "查询空闲教室失败")
            parseFreeClassroomRows(json)
        }

    /** 兼容几种金智返回结构：datas.<模块>.rows / datas.rows / 顶层 rows 或 list。 */
    private fun parseFreeClassroomRows(json: JSONObject): List<FreeClassroom> {
        val rows = json.optJSONObject("datas")?.let { d ->
            d.optJSONObject("cxxkjs")?.optJSONArray("rows")
                ?: d.optJSONObject("kxjscx")?.optJSONArray("rows")
                ?: d.optJSONArray("rows")
                ?: d.optJSONArray("list")
        }
            ?: json.optJSONArray("datas")
            ?: json.optJSONArray("rows")
            ?: json.optJSONArray("list")
            ?: return emptyList()

        val result = mutableListOf<FreeClassroom>()
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val room = firstNonEmpty(row, ClassroomEndpoint.ROOM_KEYS)
            if (room.isEmpty()) continue
            result.add(
                FreeClassroom(
                    room = room,
                    building = firstNonEmpty(row, ClassroomEndpoint.BUILDING_KEYS),
                    campus = firstNonEmpty(row, ClassroomEndpoint.CAMPUS_KEYS),
                    capacity = firstNonEmpty(row, ClassroomEndpoint.CAPACITY_KEYS).toIntOrNull(),
                    note = firstNonEmpty(row, ClassroomEndpoint.NOTE_KEYS),
                ),
            )
        }
        return result
    }

    private fun firstNonEmpty(row: JSONObject, keys: List<String>): String {
        for (key in keys) {
            val value = cleanText(row.optString(key, ""))
            if (value.isNotEmpty()) return value
        }
        return ""
    }

    override suspend fun logout() = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("$baseUrl/jwapp/sys/jwauthapp/logout.do")
                .build()
            http.newCall(req).execute().close()
        }
        subAppMutex.withLock {
            initializedSubApps.clear()
        }
        cookieStore.clearAll()
    }

    // ---- 内部请求与解析 ----

    private suspend fun ensureSubAppSession(appCode: String) {
        val already = subAppMutex.withLock { appCode in initializedSubApps }
        if (already) return
        val html = requestRaw("$baseUrl/jwapp/sys/$appCode/*default/index.do")
        if (looksLikeLoginPage(html)) {
            throw EduException("教务系统会话已失效，请重新登录", sessionExpired = true)
        }
        subAppMutex.withLock { initializedSubApps.add(appCode) }
    }

    private fun getJson(pathAndQuery: String): JSONObject {
        val raw = requestRaw(baseUrl + pathAndQuery)
        return parseJsonOrThrowExpired(raw)
    }

    private fun postFormJson(path: String, form: Map<String, String>): JSONObject {
        val fb = FormBody.Builder()
        for ((k, v) in form) fb.add(k, v)
        val req = Request.Builder()
            .url(baseUrl + path)
            .post(fb.build())
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .build()
        val raw = executeRequest(req)
        return parseJsonOrThrowExpired(raw)
    }

    private fun requestRaw(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json, text/html, */*")
            .build()
        return executeRequest(req)
    }

    private fun executeRequest(req: Request): String {
        http.newCall(req).execute().use { resp ->
            val finalUrl = resp.request.url.toString()
            if (finalUrl.contains("jwauthapp/login") || finalUrl.contains("sso.swpu.edu.cn")) {
                throw EduException("教务系统会话已失效，请重新登录", sessionExpired = true)
            }
            if (resp.code == 401 || resp.code == 403) {
                throw EduException("教务系统会话已失效，请重新登录", sessionExpired = true)
            }
            if (!resp.isSuccessful) {
                throw EduException("教务系统返回错误（HTTP ${resp.code}）")
            }
            return resp.body?.string().orEmpty()
        }
    }

    private fun parseJsonOrThrowExpired(raw: String): JSONObject {
        val trimmed = raw.trimStart()
        if (trimmed.startsWith("<")) {
            if (looksLikeLoginPage(trimmed)) {
                throw EduException("教务系统会话已失效，请重新登录", sessionExpired = true)
            }
            throw EduException("教务系统返回了异常页面")
        }
        return try {
            JSONObject(trimmed)
        } catch (_: Exception) {
            throw EduException("教务数据格式异常")
        }
    }

    private fun looksLikeLoginPage(body: String): Boolean =
        body.contains("jwauthapp") ||
            body.contains("login-index.do") ||
            body.contains("账号登录") ||
            body.contains("统一身份认证")

    private fun isApiSuccess(json: JSONObject): Boolean {
        val code = json.opt("code")?.toString() ?: return true
        return code == "0" || code == "200" || code == "success"
    }

    private fun ensureApiSuccess(json: JSONObject, fallbackMsg: String) {
        if (!isApiSuccess(json)) {
            val msg = cleanText(json.optString("msg", "")).ifEmpty { fallbackMsg }
            throw EduException(msg)
        }
    }

    private fun parseWiseduCourse(row: JSONObject): Course? {
        val start = row.optString("KSJC", "").toIntOrNull()
        val end = row.optString("JSJC", "").toIntOrNull() ?: start
        if (start == null || end == null || start <= 0 || end < start) return null
        val sections = (start..end).toList()
        val rawTime = if (start == end) "第${start}节" else "${start}-${end}节"

        val weeksText = cleanText(row.optString("ZCMC", ""))
        val weekInfo = parseWeeks(weeksText)

        val rawPlace = cleanText(row.optString("JASMC", ""))
            .ifEmpty { cleanText(row.optString("JASDM", "")) }
        val campus = when {
            rawPlace.contains("南充") -> "南充校区"
            rawPlace.contains("成都") -> "成都校区"
            else -> ""
        }
        val location = rawPlace
            .removePrefix("南充校区/")
            .removePrefix("成都校区/")
            .trim()

        val dayOfWeek = row.optString("SKXQ", "").toIntOrNull()
            ?: row.optInt("SKXQ", 1).coerceIn(1, 7)

        val type = cleanText(row.optString("KCXZDM_DISPLAY", ""))
            .ifEmpty { cleanText(row.optString("KCLBDM_DISPLAY", "")) }

        val credit = row.optDouble("XF", 0.0).takeIf { !it.isNaN() } ?: 0.0

        return Course(
            name = cleanText(row.optString("KCM", "")).ifEmpty { "未知课程" },
            teacher = cleanText(row.optString("SKJS", "")),
            location = location,
            campus = campus,
            className = cleanText(row.optString("SKBJ", "")),
            dayOfWeek = dayOfWeek,
            sections = sections,
            weeks = weekInfo.weeks,
            weeksText = weeksText,
            credit = credit,
            type = type,
            rawTime = rawTime,
        )
    }

    private fun parseWiseduGrade(row: JSONObject): GradeRecord {
        val scoreText = cleanText(row.optString("XSZCJMC", ""))
            .ifEmpty {
                val zcj = row.opt("ZCJ")
                if (zcj == null || zcj == JSONObject.NULL) "" else zcj.toString()
            }
        val jdVal = row.opt("XFJD")
        val jdText = if (jdVal == null || jdVal == JSONObject.NULL) "" else jdVal.toString()
        val xfVal = row.optDouble("XF", 0.0).takeIf { !it.isNaN() } ?: 0.0
        val pscj = cleanText(row.optString("PSCJ", ""))
        val qmcj = cleanText(row.optString("QMCJ", ""))
        val detail = listOfNotNull(
            pscj.takeIf { it.isNotEmpty() }?.let { "平时 $it" },
            qmcj.takeIf { it.isNotEmpty() }?.let { "期末 $it" },
        ).joinToString(" · ")

        return GradeRecord(
            kch = cleanText(row.optString("KCH", "")),
            kcmc = cleanText(row.optString("KCM", "")).ifEmpty { "未知课程" },
            cj = scoreText,
            xf = xfVal,
            jd = jdText,
            ksxz = cleanText(row.optString("KSLXDM_DISPLAY", "")),
            kcxzmc = cleanText(row.optString("KCXZDM_DISPLAY", ""))
                .ifEmpty { cleanText(row.optString("KCLBDM_DISPLAY", "")) },
            cjbz = detail,
            jsxm = cleanText(row.optString("SKJS", "")),
        )
    }

    private fun cleanText(s: String): String =
        if (s == "null" || s == "NULL") "" else s.trim()

    companion object {
        const val DEFAULT_HOST = "deanservices.swpu.edu.cn"
        const val DEFAULT_BASE_URL = "https://$DEFAULT_HOST"
        const val LOGIN_URL =
            "$DEFAULT_BASE_URL/jwapp/sys/jwauthapp/login-index.do?service=https%3A%2F%2Fdeanservices.swpu.edu.cn%2Fjwapp%2Fsys%2Fhomeapp%2Findex.do"
        private const val BROWSER_UA =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    }
}
