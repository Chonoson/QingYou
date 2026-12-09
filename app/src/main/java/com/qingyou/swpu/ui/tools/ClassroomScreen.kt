package com.qingyou.swpu.ui.tools

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.qingyou.swpu.QingYouApplication
import com.qingyou.swpu.data.net.WiseduSwpuClient
import com.qingyou.swpu.ui.ScreenScaffold
import com.qingyou.swpu.ui.glass.GlassTopBar
import com.qingyou.swpu.ui.theme.appPageBase
import okhttp3.HttpUrl.Companion.toHttpUrl

/** 教务平台入口（用户对「空闲教室查询」的实际访问路径）。 */
private const val CLASSROOM_URL =
    "https://deanservices.swpu.edu.cn/jwapp/sys/homeapp/home/index.html?av=1796707380067&contextPath=/jwapp#/"

/**
 * 空闲教室查询子页：应用内 WebView 打开本科教学服务平台。
 *
 * 关键点：登录页把 WebView 会话 Cookie 回写到了加密的 SessionCookieStore，
 * 这里在加载页面前把它们注入 WebView 的 CookieManager，因此不用二次登录。
 * 不保存任何查询条件，也不改动 App 与教务之间的既有会话协议。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ClassroomScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val app = QingYouApplication.deps(ctx)
    val scheme = MaterialTheme.colorScheme

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pageLoading by remember { mutableStateOf(true) }
    var canGoBack by remember { mutableStateOf(false) }

    // WebView 自身有历史时先回退；退到底时 disabled，交给外层 SlideOver 处理退出
    BackHandler(enabled = canGoBack) { webViewRef?.goBack() }

    /** 把加密存储里的教务会话 Cookie 注入 WebView。 */
    fun injectSessionCookies() {
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        runCatching {
            val httpUrl = CLASSROOM_URL.toHttpUrl()
            for (cookie in app.cookieStore.loadForRequest(httpUrl)) {
                val value = buildString {
                    append(cookie.name).append('=').append(cookie.value)
                    append("; Path=").append(cookie.path.ifEmpty { "/" })
                    if (!cookie.hostOnly) append("; Domain=").append(cookie.domain)
                    if (cookie.secure) append("; Secure")
                }
                cm.setCookie(CLASSROOM_URL, value)
            }
            cm.flush()
        }
    }

    fun openInBrowser() {
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(CLASSROOM_URL)))
        }.onFailure {
            Toast.makeText(ctx, "无法打开浏览器", Toast.LENGTH_SHORT).show()
        }
    }

    ScreenScaffold(hideBottomBar = true) {
        Box(Modifier.fillMaxSize().background(appPageBase())) {
            Column(Modifier.fillMaxSize()) {
                GlassTopBar(
                    title = "空闲教室查询",
                    backgroundColor = appPageBase(),
                    leading = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                        }
                    },
                    trailing = {
                        IconButton(onClick = { webViewRef?.reload() }) {
                            Icon(Icons.Filled.Refresh, "刷新")
                        }
                        IconButton(onClick = { openInBrowser() }) {
                            Icon(Icons.Filled.OpenInBrowser, "在浏览器中打开")
                        }
                    },
                )

                if (!app.cookieStore.hasSession()) {
                    Text(
                        "未检测到教务登录态，若页面要求登录请在页面内登录一次",
                        fontSize = 12.sp,
                        color = scheme.error,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(scheme.errorContainer.copy(alpha = 0.25f))
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }

                Box(Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { context ->
                            WebView(context).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                )
                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    useWideViewPort = true
                                    loadWithOverviewMode = true
                                    builtInZoomControls = true
                                    displayZoomControls = false
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView,
                                        request: WebResourceRequest,
                                    ): Boolean {
                                        val url = request.url.toString()
                                        if (url.startsWith("http://${WiseduSwpuClient.DEFAULT_HOST}")) {
                                            view.loadUrl("https://" + url.removePrefix("http://"))
                                            return true
                                        }
                                        if (!url.startsWith("http://") && !url.startsWith("https://")) return true
                                        if (!url.contains(WiseduSwpuClient.DEFAULT_HOST)) {
                                            runCatching {
                                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                            }
                                            return true
                                        }
                                        return false
                                    }

                                    override fun onPageStarted(
                                        view: WebView,
                                        url: String?,
                                        favicon: Bitmap?,
                                    ) {
                                        pageLoading = true
                                    }

                                    override fun onPageFinished(view: WebView, url: String?) {
                                        pageLoading = false
                                        CookieManager.getInstance().flush()
                                    }

                                    override fun doUpdateVisitedHistory(
                                        view: WebView,
                                        url: String?,
                                        isReload: Boolean,
                                    ) {
                                        canGoBack = view.canGoBack()
                                    }
                                }
                                injectSessionCookies()
                                loadUrl(CLASSROOM_URL)
                                webViewRef = this
                            }
                        },
                    )
                    if (pageLoading) {
                        CircularProgressIndicator(
                            Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 12.dp)
                                .size(28.dp),
                            strokeWidth = 2.5.dp,
                        )
                    }
                }
            }
        }
    }
}
