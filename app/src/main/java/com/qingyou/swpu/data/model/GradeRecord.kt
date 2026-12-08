package com.qingyou.swpu.data.model

import org.json.JSONObject
import java.util.Locale

/** 成绩记录。 */
data class GradeRecord(
    val kch: String,     // 课程号
    val kcmc: String,    // 课程名称
    val cj: String,      // 成绩（"85"、"优秀"、"无" 等）
    val xf: Double,      // 学分
    val jd: String,      // 教务原始绩点（兜底用）
    val ksxz: String,    // 考试性质
    val kcxzmc: String,  // 课程性质
    val cjbz: String,    // 成绩备注
    val jsxm: String,    // 教师姓名
) {
    /** 教务原始绩点数值（无法解析返回 null）。 */
    val jdValue: Double?
        get() = jd.toDoubleOrNull()

    /**
     * 挂科判定：成绩低于 60 分，或成绩注明「不及格 / 不合格」。
     * 挂科课程不产生学分，统计时整条排除（本学期学分与加权绩点的分母都不含它）。
     */
    val failed: Boolean
        get() {
            val score = cj.trim()
            if (score == "不及格" || score == "不合格") return true
            return score.toDoubleOrNull()?.let { it < 60.0 } == true
        }

    /**
     * 按统一规则计算单科绩点：
     * - 百分制分数：`>= 60` 时 `绩点 = (分数 - 60) / 10 + 1`；`< 60` 时 `0.0`
     * - 五级/两级制等第：优秀(95)→4.5，良好(85)→3.5，中等(75)→2.5，及格/合格(65)→1.5，不及格/不合格→0.0
     * - 其余非数值且无等第时回退教务原始绩点 `jdValue`
     */
    val computedGpa: Double?
        get() {
            val raw = cj.trim()
            if (raw.isEmpty() || raw == "无" || raw == "-") return null
            raw.toDoubleOrNull()?.let { score ->
                return if (score < 60.0) 0.0 else (score - 60.0) / 10.0 + 1.0
            }
            return when (raw) {
                "优秀", "优" -> 4.5
                "良好", "良" -> 3.5
                "中等", "中" -> 2.5
                "及格", "合格" -> 1.5
                "不及格", "不合格" -> 0.0
                else -> jdValue
            }
        }

    /** 格式化后的单科绩点（保留两位小数），无法计算返回空串。 */
    val computedGpaText: String
        get() = computedGpa?.let { String.format(Locale.US, "%.2f", it) } ?: ""

    companion object {
        fun fromJson(json: JSONObject): GradeRecord = GradeRecord(
            kch = json.optString("kch"),
            kcmc = json.optString("kcmc"),
            cj = json.optString("cj"),
            xf = json.optString("xf").toDoubleOrNull() ?: 0.0,
            jd = json.optString("jd"),
            ksxz = json.optString("ksxz"),
            kcxzmc = json.optString("kcxzmc"),
            cjbz = json.optString("cjbz"),
            jsxm = json.optString("jsxm"),
        )
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("kch", kch); put("kcmc", kcmc); put("cj", cj)
        put("xf", xf.toString()); put("jd", jd)
        put("ksxz", ksxz); put("kcxzmc", kcxzmc)
        put("cjbz", cjbz); put("jsxm", jsxm)
    }
}

/** 本学期成绩统计。 */
data class GradeStats(val totalCredits: Double, val avgGpa: Double)

/** 教务系统官方 GPA 与排名汇总（来自 gpacx.do）。 */
data class OfficialGpa(
    val gpa: Double,
    val rank: Int? = null,
    val requiredGpa: Double? = null,
)

/** 计算本学期成绩统计：本学期学分 + 按单科绩点公式加权的平均绩点（挂科课程不计学分，也不进绩点加权）。 */
fun computeGradeStats(records: List<GradeRecord>): GradeStats {
    var credits = 0.0
    var weighted = 0.0
    for (r in records) {
        if (r.failed) continue
        val gpa = r.computedGpa
        if (gpa != null && r.xf > 0) {
            credits += r.xf
            weighted += gpa * r.xf
        }
    }
    return GradeStats(
        totalCredits = credits,
        avgGpa = if (credits > 0) weighted / credits else 0.0,
    )
}
