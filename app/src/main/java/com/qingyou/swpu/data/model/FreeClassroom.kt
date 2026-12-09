package com.qingyou.swpu.data.model

/**
 * 空闲教室查询条件。
 *
 * 依据 2026-12-09 实际抓包确认的契约（kxjas.cxkxjs.do）：
 * - [date] 为查询日期，格式 yyyy-MM-dd（接口字段 KXRQ）
 * - [sectionStart] / [sectionEnd] 为节次范围 1..12（接口字段 KSJC / JSJC）
 * - [campusCode] 为校区代码："01"=南充校区，"02"=成都校区（接口字段 XXXQDM）
 */
data class FreeClassroomQuery(
    val date: String,
    val sectionStart: Int,
    val sectionEnd: Int,
    val campusCode: String = "01",
)

/** 一条空闲教室结果；字段均来自教务接口，不在本机持久化。 */
data class FreeClassroom(
    val room: String,
    val building: String = "",
    val campus: String = "",
    val capacity: Int? = null,
    val note: String = "",
)
