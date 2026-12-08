package com.qingyou.swpu.data.model

/** 节次时间（上课起止时间）。 */
data class SectionTime(val section: Int, val start: String, val end: String)

/**
 * 西南石油大学官方教学日历作息时间表（12 节，每节 45 分钟）：
 * - 上午 1-5 节：08:00 起
 * - 下午 6-9 节：14:30 起
 * - 晚上 10-12 节：19:00 起
 */
val kDefaultSectionTimes: List<SectionTime> = listOf(
    SectionTime(1, "08:00", "08:45"),
    SectionTime(2, "08:50", "09:35"),
    SectionTime(3, "09:50", "10:35"),
    SectionTime(4, "10:40", "11:25"),
    SectionTime(5, "11:30", "12:15"),
    SectionTime(6, "14:30", "15:15"),
    SectionTime(7, "15:20", "16:05"),
    SectionTime(8, "16:20", "17:05"),
    SectionTime(9, "17:10", "17:55"),
    SectionTime(10, "19:00", "19:45"),
    SectionTime(11, "19:50", "20:35"),
    SectionTime(12, "20:40", "21:25"),
)
