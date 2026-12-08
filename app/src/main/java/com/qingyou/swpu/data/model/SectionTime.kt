package com.qingyou.swpu.data.model

/** 节次时间（上课起止时间）。 */
data class SectionTime(val section: Int, val start: String, val end: String)

/**
 * 西南石油大学默认 12 节作息时间表（成都/南充校区通用参考，每节 45 分钟）。
 * - 上午 1-5 节：08:00 起
 * - 下午 6-9 节：14:30 起（与教务平台 teachingSchedule/detail.do 返回的 14:30-16:05 一致）
 * - 晚上 10-12 节：19:00 起
 */
val kDefaultSectionTimes: List<SectionTime> = listOf(
    SectionTime(1, "08:00", "08:45"),
    SectionTime(2, "08:50", "09:35"),
    SectionTime(3, "09:55", "10:40"),
    SectionTime(4, "10:45", "11:30"),
    SectionTime(5, "11:35", "12:20"),
    SectionTime(6, "14:30", "15:15"),
    SectionTime(7, "15:20", "16:05"),
    SectionTime(8, "16:25", "17:10"),
    SectionTime(9, "17:15", "18:00"),
    SectionTime(10, "19:00", "19:45"),
    SectionTime(11, "19:50", "20:35"),
    SectionTime(12, "20:40", "21:25"),
)
