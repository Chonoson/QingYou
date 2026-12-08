package com.qingyou.swpu.data.model

/** 西南石油大学教务处官网栏目。 */
enum class NewsCategory(val code: String, val label: String) {
    TZGG("tzgg", "通知公告"),
    XWBD("xwbd", "新闻报道"),
}

/** 教务处文章列表项（公开信息，不含个人隐私）。 */
data class NewsItem(
    val title: String,
    val date: String,
    val url: String,
    val category: NewsCategory,
)

/** 教务处文章附件。 */
data class NewsAttachment(
    val name: String,
    val url: String,
)

/** 教务处文章详情。 */
data class NewsDetail(
    val title: String,
    val date: String,
    val author: String,
    val contentText: String,
    val attachments: List<NewsAttachment>,
)
