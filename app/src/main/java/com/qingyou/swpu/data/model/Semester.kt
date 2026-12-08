package com.qingyou.swpu.data.model

/**
 * 学年学期。
 * - `xnm`: 起始学年，如 `"2026"`（表示 2026-2027 学年）
 * - `xqm`: 内部标准编码，`"3"`=秋季/第1学期，`"12"`=春季/第2学期，`"16"`=夏季/第3短学期
 * - [wiseduCode]: 转换为金智教务系统的 `XNXQDM` 参数，如 `"2026-2027-1"`
 */
data class Semester(val xnm: String, val xqm: String) {

    /** 学期编码 → 名称：3=第1学期（秋），12=第2学期（春），16=第3学期（短学期）。 */
    val xqmc: String
        get() = XQM_NAMES[xqm] ?: "学期$xqm"

    val yearRange: String
        get() {
            val start = xnm.toIntOrNull() ?: 0
            return "$xnm-${start + 1}"
        }

    val label: String
        get() = "$yearRange $xqmc"

    /** 金智教务系统学期编码，如 `"2026-2027-1"`。 */
    val wiseduCode: String
        get() {
            val termIndex = when (xqm) {
                "12" -> "2"
                "16" -> "3"
                else -> "1"
            }
            return "$yearRange-$termIndex"
        }

    /** 仅第1/2学期。第3学期（16）是教务预留的短学期，不进入课表、考试与成绩主列表。 */
    val isStandard: Boolean
        get() = xqm == "3" || xqm == "12"

    /** 学期时间序号（越大越新）：第 1 学期=0，第 2 学期=1，短学期=2。 */
    val rank: Int
        get() {
            val y = xnm.toIntOrNull() ?: 0
            val q = when (xqm) {
                "12" -> 1
                "16" -> 2
                else -> 0
            }
            return y * 10 + q
        }

    companion object {
        val XQM_NAMES = mapOf("3" to "第1学期", "12" to "第2学期", "16" to "第3学期")

        /** 解析金智教务学期编码（如 `"2026-2027-1"` → `Semester("2026", "3")`）。 */
        fun fromWiseduCode(code: String): Semester? {
            val m = Regex("""^(\d{4})-\d{4}-([123])$""").matchEntire(code.trim()) ?: return null
            val xnm = m.groupValues[1]
            val xqm = when (m.groupValues[2]) {
                "2" -> "12"
                "3" -> "16"
                else -> "3"
            }
            return Semester(xnm = xnm, xqm = xqm)
        }
    }
}
