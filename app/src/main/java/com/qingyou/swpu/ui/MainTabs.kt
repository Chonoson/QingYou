package com.qingyou.swpu.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.zIndex
import com.qingyou.swpu.ui.exams.ExamsScreen
import com.qingyou.swpu.ui.schedule.ScheduleScreen
import com.qingyou.swpu.ui.schedule.ScheduleSearchScreen
import com.qingyou.swpu.ui.settings.SettingsScreen
import com.qingyou.swpu.ui.tools.ToolsScreen
import com.qingyou.swpu.ui.wallpaper.Wallpaper
import kotlinx.coroutines.launch

/**
 * 主界面：课表(0) / 考试(1) 两个底栏 tab + 设置/工具箱覆盖页 + 搜索浮层。
 * 玻璃外壳（含底栏）在此层单实例——主 tab 切换只换 [AppScreen]
 * body 里的 [AnimatedContent]，底栏/顶栏浮层恒定不重建；主 tab 间切页 =
 * 新页 96%→100% 缩放 + 淡入（从内打开）。
 *
 * 全局「更多」菜单由 [AppScreen] 持有（顶栏「⋮」或侧栏右上角触发），
 * 因此考试等任意页面都能换学期/导出/进工具箱，不再依赖课表页。
 *
 * 覆盖页（设置/工具箱）按宽度分两套打开方式：
 * - 手机：[PredictiveSlideOver] 右滑覆盖 + 跟手预测性返回；
 * - 平板（≥600dp）：原地静态切换（对齐 Nexio 的平板做法，不要滑动动画）——
 *   覆盖页直接替换主内容，系统返回用普通 BackHandler 关闭。
 */
@Composable
fun MainTabs(
    onLogout: () -> Unit,
    onRelogin: () -> Unit = {},
    openSettingsRequest: Int = 0,
    onSettingsRequestHandled: () -> Unit = {},
) {
    // tab：底栏 0/1；settingsOpen/toolsOpen：两种覆盖页（互斥）；searchOpen：搜索浮层
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var toolsOpen by rememberSaveable { mutableStateOf(false) }
    var toolsInitialSub by rememberSaveable { mutableStateOf<String?>(null) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    // 开屏广告摇一摇 → 直达设置页：数值自增即触发（初始 0 不动作），处理完由 AppRoot 归零
    LaunchedEffect(openSettingsRequest) {
        if (openSettingsRequest > 0) {
            searchOpen = false
            toolsOpen = false
            settingsOpen = true
            onSettingsRequestHandled()
        }
    }
    // 导航目标：2 = 工具箱覆盖页，3 = 设置覆盖页，4 = 课程搜索，5 = 月视图日历，6 = 教务处通知；其余 = 切主 tab 并关闭覆盖页
    fun navigate(dest: Int) {
        when (dest) {
            2 -> {
                settingsOpen = false
                toolsInitialSub = null
                toolsOpen = true
            }
            3 -> {
                toolsOpen = false
                toolsInitialSub = null
                settingsOpen = true
            }
            4 -> searchOpen = true
            5 -> {
                settingsOpen = false
                toolsInitialSub = "calendar"
                toolsOpen = true
            }
            6 -> {
                settingsOpen = false
                toolsInitialSub = "news"
                toolsOpen = true
            }
            else -> {
                settingsOpen = false
                toolsOpen = false
                toolsInitialSub = null
                searchOpen = false
                tab = dest
            }
        }
    }
    val overlayOpen = settingsOpen || toolsOpen
    // 平板端 UI（Beta）开关：关闭时全端保持手机式布局（覆盖页仍走滑动 + 预测性返回）
    val isWide = TabletUi.enabled.value && LocalConfiguration.current.screenWidthDp >= 600

    // 主 tab 内容（两种打开方式共用）：两页常驻组合，切页只做图层过渡。
    // 原 AnimatedContent 会在转场帧里现组合新页面，底栏指示器跟着掉帧。
    @Composable
    fun MainTabBody() {
        Box(Modifier.fillMaxSize()) {
            RetainedTabPage(active = tab == 0) {
                ScheduleScreen(
                    onLogout = onLogout,
                    onNavigate = { navigate(it) },
                    onRelogin = onRelogin,
                )
            }
            RetainedTabPage(active = tab == 1) {
                ExamsScreen(onLogout = onLogout, onNavigate = { navigate(it) })
            }
        }
    }

    if (!overlayOpen) {
        androidx.activity.compose.BackHandler(enabled = !searchOpen && tab != 0) { tab = 0 }
    } else if (isWide) {
        // 平板覆盖页：普通返回关闭（无预测动画，静态切换语义）
        androidx.activity.compose.BackHandler(enabled = true) {
            settingsOpen = false
            toolsOpen = false
        }
    }
    AppScreen(
        selectedIndex = tab,
        onSelect = { navigate(it) },
        onSearch = { navigate(4) },
        onOpenSettings = { navigate(3) },
        onOpenTools = { navigate(2) },
        onOpenCalendar = { navigate(5) },
        onOpenNews = { navigate(6) },
        // 设置页打开时侧栏高亮「设置」（次级项）；工具箱无侧栏条目，维持主 tab 高亮
        railSelectedIndex = if (settingsOpen) NavDests.size + 1 else null,
        // 搜索是原生展开的全屏浮层：底栏在它展开期间同步退场
        bottomBarSuppressed = searchOpen,
        fullScreenOverlay = {
            ScheduleSearchScreen(
                expanded = searchOpen,
                onBack = { searchOpen = false },
                // 与当前页面同一壁纸策略：课表页恒显示，其他页仅在全局壁纸时显示
                showWallpaper = Wallpaper.shown && (Wallpaper.global.value || tab == 0),
            )
        },
    ) {
        if (isWide) {
            // 平板：覆盖页原地替换（Nexio 式静态切换，不滑动、不保留父页组合）
            when {
                settingsOpen -> SettingsScreen(
                    onLogout = onLogout,
                    onNavigate = { navigate(it) },
                )
                toolsOpen -> ToolsScreen(
                    initialSub = toolsInitialSub,
                    onBack = {
                        toolsOpen = false
                        toolsInitialSub = null
                    },
                )
                else -> MainTabBody()
            }
        } else {
            PredictiveSlideOver<String>(
                childKey = when {
                    settingsOpen -> "settings"
                    toolsOpen -> "tools"
                    else -> null
                },
                onRequestClose = {
                    settingsOpen = false
                    toolsOpen = false
                },
                parent = { MainTabBody() },
                child = { key ->
                    when (key) {
                        "settings" -> SettingsScreen(
                            onLogout = onLogout,
                            onNavigate = { navigate(it) },
                        )
                        "tools" -> ToolsScreen(
                            initialSub = toolsInitialSub,
                            onBack = {
                                toolsOpen = false
                                toolsInitialSub = null
                            },
                        )
                    }
                },
            )
        }
    }
}

/**
 * 常驻主 tab 页：切页只动画透明度/缩放，不销毁页面。
 * 非活动页屏蔽触摸与无障碍语义，并抑制其 ScreenScaffold 浮层/底栏注册。
 */
@Composable
private fun RetainedTabPage(
    active: Boolean,
    content: @Composable () -> Unit,
) {
    val alpha = remember { Animatable(if (active) 1f else 0f) }
    val scale = remember { Animatable(1f) }
    var initialized by remember { mutableStateOf(false) }
    LaunchedEffect(active) {
        // 首次组合直接落在目标状态，不播放切页动画
        if (!initialized) {
            initialized = true
            return@LaunchedEffect
        }
        if (active) {
            scale.snapTo(0.96f)
            launch {
                scale.animateTo(1f, tween(190, easing = LinearOutSlowInEasing))
            }
            alpha.animateTo(1f, tween(190))
        } else {
            alpha.animateTo(0f, tween(90))
        }
    }
    val inheritedSuppressed = LocalHostSuppressed.current
    Box(
        Modifier
            .fillMaxSize()
            .zIndex(if (active) 1f else 0f)
            .graphicsLayer {
                this.alpha = alpha.value
                scaleX = scale.value
                scaleY = scale.value
            }
            .then(
                if (active) {
                    Modifier
                } else {
                    // 透明度为 0 的页面仍参与绘制：挡住触摸与无障碍焦点
                    Modifier
                        .clearAndSetSemantics { }
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent(PointerEventPass.Initial)
                                        .changes.forEach { it.consume() }
                                }
                            }
                        }
                },
            ),
    ) {
        CompositionLocalProvider(
            LocalHostSuppressed provides (inheritedSuppressed || !active),
        ) {
            content()
        }
    }
}