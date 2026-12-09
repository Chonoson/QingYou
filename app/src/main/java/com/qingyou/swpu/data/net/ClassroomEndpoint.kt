package com.qingyou.swpu.data.net

import com.qingyou.swpu.data.model.FreeClassroomQuery

/**
 * 空闲教室接口配置 —— 契约已按 2026-12-09 实际抓包确认。
 *
 * 请求：
 * - POST https://deanservices.swpu.edu.cn/jwapp/sys/kxjas/modules/kxjscx/cxkxjs.do
 * - 表单参数见 [formParams]；预热路径为 kxjas 应用下的 default 首页（详见 SUB_APP 说明）
 *
 * 返回：
 * - {"code":"0","datas":{"rows":[...]},"totalSize":N,"success":true}
 * - 行字段：JASMC=教室名（如"第二教学楼2105"）、KXJC=空闲节次（如"6-7节"）、
 *   JASDM=教室代码、XXXQDM/XQDM=校区
 *
 * 说明：querySetting 是金智的规则数组，本文件按抓包原样重建，仅把
 * 日期(KXRQ)/节次(KSJC,JSJC,KXJC)/校区(XXXQDM) 替换为用户在 App 里选的值。
 * 其余固定项（教学楼 JXLDM=2、教室类型 JASLXDM=1、座位数区间等）沿用抓包值。
 * 若想查其它教学楼/教室类型，把下方 FIXED_* 常量改成抓包对应 code 即可。
 *
 * 合规：只发用户主动触发的单次只读查询，不定时抓取、不缓存结果。
 */
object ClassroomEndpoint {

    /** 子应用代码：用于预热会话 Cookie（对应 *default/index.do）。 */
    const val SUB_APP = "kxjas"

    /** 查询接口路径（相对 baseUrl）。 */
    const val QUERY_PATH = "/jwapp/sys/kxjas/modules/kxjscx/cxkxjs.do"

    /** true=POST 表单。 */
    const val USE_POST = true

    // 以下为抓包中的固定筛选值，需要查其它教学楼/类型时改这里。
    private const val FIXED_BUILDING_CODE = "2"     // 第二教学楼
    private const val FIXED_ROOM_TYPE_CODE = "1"    // 多媒体教室
    private const val SEAT_CLASS_MIN = "0"
    private const val SEAT_CLASS_MAX = "200"
    private const val SEAT_EXAM_MIN = "0"
    private const val SEAT_EXAM_MAX = "200"

    /**
     * 构造表单参数。
     *
     * 顶层字段与 querySetting 内的第二条规则集一一对应（金智要求两边一致）；
     * 第一条规则集带 caption/value_display，是页面回显用的，同样保留。
     */
    fun formParams(q: FreeClassroomQuery): Map<String, String> {
        val date = q.date
        val start = q.sectionStart.toString()
        val end = q.sectionEnd.toString()
        val campus = q.campusCode
        val building = FIXED_BUILDING_CODE
        val roomType = FIXED_ROOM_TYPE_CODE

        val setting = buildQuerySetting(
            date = date,
            start = start,
            end = end,
            campus = campus,
            building = building,
            roomType = roomType,
        )

        // 用 LinkedHashMap 保持与抓包一致的顺序
        return linkedMapOf(
            "XXXQDM" to campus,
            "JXLDM" to building,
            "JASLXDM" to roomType,
            "KXRQ" to date,
            "JSJC" to end,
            "KXJC" to start,
            "KSJC" to start,
            "SKZWS" to SEAT_CLASS_MIN,
            "JSSKZWS" to SEAT_CLASS_MAX,
            "KSSKZWS" to SEAT_CLASS_MIN,
            "KSZWS" to SEAT_EXAM_MIN,
            "JSKSZWS" to SEAT_EXAM_MAX,
            "KSKSZWS" to SEAT_EXAM_MIN,
            "querySetting" to setting,
            "pageSize" to "10",
            "pageNumber" to "1",
        )
    }

    /**
     * 重建抓包里的 querySetting 规则数组。
     * 每条规则用固定键顺序，与浏览器一致，避免后端解析差异。
     */
    private fun buildQuerySetting(
        date: String,
        start: String,
        end: String,
        campus: String,
        building: String,
        roomType: String,
    ): String {
        val rules = mutableListOf<String>()

        // ---- 第一段：带 caption / value_display 的回显规则 ----
        rules += displayRule("XXXQDM", "学校校区", "m_value_equal", "cbl_m_List", campus, "南充校区")
        rules += displayRule("JXLDM", "教学楼", "m_value_equal", "cbl_m_List", building, "第二教学楼")
        rules += displayRule("JASLXDM", "教室类型", "m_value_equal", "cbl_m_List", roomType, "多媒体教室")
        rules += displayRule("KXRQ", "空闲日期", "equal", "cbl_Other", date, null)
        rules += displayNumberRule("KXJC", "空闲节次", "lessEqual", "cbl_Other", end, builderFirst = true)
        rules += displayNumberRule("KXJC", "空闲节次", "moreEqual", "cbl_String", start, builderFirst = false)
        rules += displayNumberRule("SKZWS", "上课座位数", "lessEqual", "cbl_Other", SEAT_CLASS_MAX, builderFirst = true)
        rules += displayNumberRule("SKZWS", "上课座位数", "moreEqual", "cbl_Other", SEAT_CLASS_MIN, builderFirst = false)
        rules += displayNumberRule("KSZWS", "考试座位数", "lessEqual", "cbl_Other", SEAT_EXAM_MAX, builderFirst = true)
        // 注：抓包原文此条 caption 为"考课座位数"（原始错别字），保持一致以免后端解析差异
        rules += displayNumberRule("KSZWS", "考课座位数", "moreEqual", "cbl_Other", SEAT_EXAM_MIN, builderFirst = false)

        // ---- 第二段：后端实际使用的精简规则（value + linkOpt + builder）----
        rules += shortRule("XXXQDM", campus)
        rules += shortRule("JXLDM", building)
        rules += shortRule("JASLXDM", roomType)
        rules += shortRule("KXRQ", date)
        rules += shortRule("JSJC", end)
        rules += shortRule("KXJC", start)
        rules += shortRule("KSJC", start)
        rules += shortRule("SKZWS", SEAT_CLASS_MIN)
        rules += shortRule("JSSKZWS", SEAT_CLASS_MAX)
        rules += shortRule("KSSKZWS", SEAT_CLASS_MIN)
        rules += shortRule("KSZWS", SEAT_EXAM_MIN)
        rules += shortRule("JSKSZWS", SEAT_EXAM_MAX)
        rules += shortRule("KSKSZWS", SEAT_EXAM_MIN)

        return rules.joinToString(",", "[", "]")
    }

    private fun quote(v: String) = "\"${v.replace("\\", "\\\\").replace("\"", "\\\"")}\""

    private fun displayRule(
        name: String,
        caption: String,
        builder: String,
        builderList: String,
        value: String,
        valueDisplay: String?,
    ): String {
        val displayPart = if (valueDisplay == null) "" else
            ",\"value_display\":${quote(valueDisplay)}"
        return "{\"name\":${quote(name)},\"caption\":${quote(caption)}," +
            "\"linkOpt\":\"AND\",\"builderList\":${quote(builderList)}," +
            "\"builder\":${quote(builder)},\"value\":${quote(value)}$displayPart}"
    }

    private fun displayNumberRule(
        name: String,
        caption: String,
        builder: String,
        builderList: String,
        value: String,
        builderFirst: Boolean = true,
    ): String {
        // 抓包中前 4 条数字规则（KXJC lessEqual 等）builder 在前，
        // 后 2 条（KXJC moreEqual / SKZWS moreEqual）linkOpt 在前；键顺序保持一致更稳妥。
        val middle = if (builderFirst) {
            "\"builder\":${quote(builder)},\"linkOpt\":\"AND\",\"builderList\":${quote(builderList)}"
        } else {
            "\"linkOpt\":\"AND\",\"builderList\":${quote(builderList)},\"builder\":${quote(builder)}"
        }
        return "{\"name\":${quote(name)},\"caption\":${quote(caption)},$middle,\"value\":${quote(value)}}"
    }

    private fun shortRule(name: String, value: String): String =
        "{\"name\":${quote(name)},\"value\":${quote(value)}," +
            "\"linkOpt\":\"AND\",\"builder\":\"equal\"}"

    /** 教室名称。抓包确认字段为 JASMC。 */
    val ROOM_KEYS = listOf("JASMC", "JSMC", "JASDM", "roomName", "CDMC")

    /** 教学楼。可能独立字段，也可能只嵌在 JASMC 里。 */
    val BUILDING_KEYS = listOf("JXLMC", "JXLDM", "buildingName", "JXL")

    /** 校区。抓包返回里 XQDM 可能为 null，XXXQDM 为校区代码。 */
    val CAMPUS_KEYS = listOf("XQMC", "XXXQMC", "XXXQDM", "XQDM", "campusName")

    /** 容量（抓包未见明确字段，保留候选兜底）。 */
    val CAPACITY_KEYS = listOf("JXRS", "RS", "capacity", "SKZWS")

    /** 备注/空闲节次。抓包确认 KXJC 为"6-7节"这类文本。 */
    val NOTE_KEYS = listOf("KXJC", "ZT", "SFCXZ", "note")
}
