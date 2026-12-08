package com.qingyou.swpu.data.net

import android.text.Html
import com.qingyou.swpu.data.model.NewsAttachment
import com.qingyou.swpu.data.model.NewsCategory
import com.qingyou.swpu.data.model.NewsDetail
import com.qingyou.swpu.data.model.NewsItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * 西南石油大学教务处官网（`https://www.swpu.edu.cn/dean/`）新闻与通知客户端。
 *
 * 隐私与缓存边界：
 * - 公开栏目免登录访问，使用独立无 Cookie 的 OkHttpClient，不携带任何学生身份信息。
 * - 列表缓存仅保存在 `cacheDir/dean_news_cache.json`（公共缓存），与 `filesDir` 个人数据严格隔离，
 *   用户可在设置页随时一键清空。
 */
class SwpuDeanNewsClient(private val cacheDir: File) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private fun cacheFile(): File = File(cacheDir, "dean_news_cache.json")

    /** 读取本地公共缓存。 */
    suspend fun loadCached(category: NewsCategory): List<NewsItem> = withContext(Dispatchers.IO) {
        try {
            val f = cacheFile()
            if (!f.exists()) return@withContext emptyList()
            val root = JSONObject(f.readText())
            val arr = root.optJSONArray(category.code) ?: return@withContext emptyList()
            val list = mutableListOf<NewsItem>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list.add(
                    NewsItem(
                        title = o.optString("title", ""),
                        date = o.optString("date", ""),
                        url = o.optString("url", ""),
                        category = category,
                    ),
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** 拉取指定栏目最新列表并更新公共缓存。 */
    suspend fun fetchList(category: NewsCategory): List<NewsItem> = withContext(Dispatchers.IO) {
        val pageUrl = "$DEAN_BASE_URL${category.code}.htm"
        val html = getHtml(pageUrl)
        val items = parseListHtml(html, category, pageUrl)
        if (items.isNotEmpty()) {
            saveCached(category, items)
        }
        items
    }

    /** 拉取文章正文与附件链接。 */
    suspend fun fetchDetail(item: NewsItem): NewsDetail = withContext(Dispatchers.IO) {
        val html = getHtml(item.url)
        parseDetailHtml(html, item)
    }

    /** 清空教务通知公共缓存。 */
    suspend fun clearCache() = withContext(Dispatchers.IO) {
        runCatching { cacheFile().delete() }
        Unit
    }

    private fun getHtml(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android) QingYou/1.0")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw EduException("教务处官网返回错误（HTTP ${resp.code}）")
            }
            return resp.body?.string().orEmpty()
        }
    }

    private fun saveCached(category: NewsCategory, items: List<NewsItem>) {
        runCatching {
            val f = cacheFile()
            val root = if (f.exists()) runCatching { JSONObject(f.readText()) }.getOrDefault(JSONObject()) else JSONObject()
            val arr = JSONArray()
            for (it in items) {
                arr.put(
                    JSONObject().apply {
                        put("title", it.title)
                        put("date", it.date)
                        put("url", it.url)
                    },
                )
            }
            root.put(category.code, arr)
            f.writeText(root.toString())
        }
    }

    internal fun parseListHtml(
        html: String,
        category: NewsCategory,
        baseUrl: String = DEAN_BASE_URL,
    ): List<NewsItem> {
        val listBlock = Regex(
            """<ul[^>]*class="[^"]*list-ul[^"]*"[^>]*>(.*?)</ul>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        ).find(html)?.groupValues?.get(1)
            ?: Regex(
                """<div[^>]*class="[^"]*r_list[^"]*"[^>]*>.*?<ul[^>]*>(.*?)</ul>""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
            ).find(html)?.groupValues?.get(1)
            ?: return emptyList()

        val liRe = Regex("""<li\b[^>]*>(.*?)</li>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val aRe = Regex(
            """<a\b[^>]*href="([^"]*)"[^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val dateRe = Regex("""(\d{4}[-/.年]\d{1,2}[-/.月]\d{1,2})""")

        val out = mutableListOf<NewsItem>()
        for (m in liRe.findAll(listBlock)) {
            val li = m.groupValues[1]
            val am = aRe.find(li) ?: continue
            val href = am.groupValues[1].trim()
            val title = htmlToPlain(am.groupValues[2]).trim()
            if (href.isEmpty() || title.isEmpty()) continue
            val dateRaw = dateRe.find(li)?.groupValues?.get(1)
                ?.replace('年', '-')
                ?.replace('月', '-')
                ?.replace('/', '-')
                ?.replace('.', '-')
                .orEmpty()
            val fullUrl = resolveUrl(baseUrl, href)
            out.add(NewsItem(title = title, date = dateRaw, url = fullUrl, category = category))
        }
        return out
    }

    internal fun parseDetailHtml(html: String, item: NewsItem): NewsDetail {
        val contentHtml = Regex(
            """<div[^>]*class="[^"]*v_news_content[^"]*"[^>]*>(.*?)</div>\s*(?:</div>|</form>|<div)""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        ).find(html)?.groupValues?.get(1)
            ?: Regex(
                """<div[^>]*class="[^"]*v_news_content[^"]*"[^>]*>(.*?)</div>""",
                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
            ).find(html)?.groupValues?.get(1)
            ?: ""

        val date = Regex("""id="lbDate"[^>]*>(.*?)</""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.get(1)?.let { htmlToPlain(it).trim() }
            ?.ifEmpty { item.date }
            ?: item.date

        val author = Regex("""作者：([^｜<\n]+)""")
            .find(htmlToPlain(html))?.groupValues?.get(1)?.trim().orEmpty()

        val attachments = mutableListOf<NewsAttachment>()
        val attachRe = Regex(
            """<a\b[^>]*href="([^"]*DownloadAttachUrl[^"]*)"[^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        for (am in attachRe.findAll(html)) {
            val url = resolveUrl(item.url, am.groupValues[1].trim())
            val name = htmlToPlain(am.groupValues[2]).trim().ifEmpty { "附件" }
            if (attachments.none { it.url == url }) {
                attachments.add(NewsAttachment(name = name, url = url))
            }
        }

        val plainBody = htmlToReadableBody(contentHtml)
            .ifEmpty { "正文暂不支持内嵌解析，可点击右上角在浏览器中查看原文。" }

        return NewsDetail(
            title = item.title,
            date = date,
            author = author,
            contentText = plainBody,
            attachments = attachments,
        )
    }

    private fun resolveUrl(base: String, relative: String): String {
        if (relative.startsWith("http://") || relative.startsWith("https://")) {
            return if (relative.startsWith("http://www.swpu.edu.cn")) {
                "https://" + relative.removePrefix("http://")
            } else {
                relative
            }
        }
        return runCatching {
            val resolved = URI(base).resolve(relative).toString()
            if (resolved.startsWith("http://www.swpu.edu.cn")) {
                "https://" + resolved.removePrefix("http://")
            } else {
                resolved
            }
        }.getOrDefault(DEAN_BASE_URL + relative.trimStart('/'))
    }

    private fun htmlToPlain(fragment: String): String =
        Html.fromHtml(fragment, Html.FROM_HTML_MODE_COMPACT)
            .toString()
            .replace('\u00A0', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun htmlToReadableBody(fragment: String): String {
        if (fragment.isBlank()) return ""
        val withBreaks = fragment
            .replace(Regex("""(?i)<br\s*/?>"""), "\n")
            .replace(Regex("""(?i)</p>|</div>|</tr>|</li>"""), "\n")
        return Html.fromHtml(withBreaks, Html.FROM_HTML_MODE_COMPACT)
            .toString()
            .replace('\u00A0', ' ')
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")
    }

    companion object {
        const val DEAN_BASE_URL = "https://www.swpu.edu.cn/dean/"
    }
}
