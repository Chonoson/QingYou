package com.qingyou.swpu.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.qingyou.swpu.QingYouApplication
import com.qingyou.swpu.data.pref.ThemeMode
import com.qingyou.swpu.ui.wallpaper.Wallpaper
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme as miuixDarkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme as miuixLightColorScheme

/** 与 Flutter 版 AppTheme 对齐的 Material 3 主题。
 *  说明：ColorScheme 由 seed 派生时，Container/Secondary 等派生色与 Flutter
 *  fromSeed 输出存在微小差异；P2 UI 阶段按对照结果细调。
 */
private val LightColors = lightColorScheme(
    primary = Seed,
    surface = LightSurface,
    onSurface = LightOnSurface,
    // background 同步覆盖：Scaffold 等默认取 background，
    // M3 由 seed 派生的默认 background 带暖红调，导致内容区与顶栏(surface)色不一致
    background = LightSurface,
    onBackground = LightOnSurface,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHighest = LightSurfaceContainer,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
)

private val DarkColors = darkColorScheme(
    primary = Seed,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    background = DarkSurface,
    onBackground = DarkOnSurface,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHighest = DarkSurfaceContainer,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
)

private val MiuixLightColors = miuixLightColorScheme(
    primary = Seed,
    onPrimaryContainer = LightSurface,
    primaryContainer = Seed.copy(alpha = 0.12f),
    background = LightSurface,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceContainer = LightSurfaceContainer,
    onSurfaceContainer = LightOnSurface,
    // 搜索浮层静止态（输入胶囊/关闭键）的实底：与分类条静止白轨同色，
    // 灰底页面上的白轨才是可辨认的"未滚动态"
    surfaceContainerHigh = LightSurface,
    onSurfaceContainerHigh = LightOnSurfaceVariant,
    surfaceContainerHighest = LightPageBase,
    onSurfaceContainerHighest = LightOnSurface,
    onSurfaceVariantSummary = LightOnSurfaceVariant,
    onSurfaceVariantActions = LightOutline,
    outline = LightOutlineVariant,
    dividerLine = LightOutlineVariant,
)

private val MiuixDarkColors = miuixDarkColorScheme(
    primary = Seed,
    onPrimaryContainer = DarkSurface,
    primaryContainer = Seed.copy(alpha = 0.28f),
    background = DarkSurface,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceContainer = DarkSurfaceContainer,
    onSurfaceContainer = DarkOnSurface,
    surfaceContainerHigh = DarkSurfaceContainer,
    onSurfaceContainerHigh = DarkOnSurfaceVariant,
    surfaceContainerHighest = DarkSurfaceContainer,
    onSurfaceContainerHighest = DarkOnSurface,
    onSurfaceVariantSummary = DarkOnSurfaceVariant,
    onSurfaceVariantActions = DarkOutline,
    outline = DarkOutlineVariant,
    dividerLine = DarkOutlineVariant,
)

/** 中性页面基色：浅色 [LightPageBase] 灰底，深色主题 surface。 */
@Composable
fun appPageBase(): Color =
    if (isSystemInDarkTheme()) MaterialTheme.colorScheme.surface else LightPageBase

/** 中性灰底上的卡片色：浅色近白，深色一档浮起（surfaceContainer）。 */
@Composable
fun appCardBase(): Color =
    if (isSystemInDarkTheme()) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface

/**
 * 课表页基色：对齐 Nexio 的近白灰 #F7F7F7（浅色）。
 * 课表以彩色课程块为主体，不用设置族的深一档灰底，否则课程块辨识度不足
 * （2026-12-03 用户反馈）；深色仍用主题 surface。
 */
@Composable
fun schedulePageBase(): Color =
    if (isSystemInDarkTheme()) MaterialTheme.colorScheme.surface else Color(0xFFF7F7F7)

@Composable
fun QingYouTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val miuixColors = if (darkTheme) MiuixDarkColors else MiuixLightColors
    MiuixTheme(colors = miuixColors) {
        MaterialTheme(
            colorScheme = colors,
        ) {
            // MaterialTheme 不设 LocalContentColor；未指定 color 的 Text 会落到平台默认黑色
            // （浅色下恰好正确、深色下课程名/考试时间等仍为黑）。全局兜底主题色，
            // 已显式取色或自带 contentColor 的组件不受影响。
            CompositionLocalProvider(LocalContentColor provides colors.onBackground) {
                content()
            }
        }
    }
}

/**
 * 应用主题入口：深浅色策略由 [ThemeMode] 决定（跟随系统 / 跟随壁纸 / 固定浅色 / 固定深色）。
 *
 * 跟随壁纸对齐 Nexio 的 ThemeMode.FOLLOW_WALLPAPER：壁纸正在显示且已采样到平均色时，
 * 亮壁纸→浅色、暗壁纸→深色；无壁纸/未开启时回退系统。
 * 除给 [QingYouTheme] 传 darkTheme 外，还覆写 [LocalConfiguration] 的 night 位，
 * 让全库所有 `isSystemInDarkTheme()`（课程配色、壁纸让位、页面底色等）一起翻转；
 * 系统栏图标也不走系统配置，这里按有效主题手动刷新，避免黑页配深图标。
 */
@Composable
fun QingYouAppTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { QingYouApplication.deps(context).store }
    val themeMode by store.themeModeFlow().collectAsState(initial = store.loadThemeMode())

    val systemDark = isSystemInDarkTheme()
    val avg = Wallpaper.avgColor.value
    val wallpaperKnown = Wallpaper.shown && avg != Color.Unspecified
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.FOLLOW_WALLPAPER -> if (wallpaperKnown) avg.luminance() < 0.5f else systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val systemBars = LocalView.current
    SideEffect {
        val activity = systemBars.context.findActivity() ?: return@SideEffect
        WindowCompat.getInsetsController(activity.window, systemBars).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !darkTheme
        }
    }

    val configuration = LocalConfiguration.current
    val themedConfiguration = remember(configuration, darkTheme) {
        Configuration(configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (darkTheme) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
    }
    CompositionLocalProvider(LocalConfiguration provides themedConfiguration) {
        QingYouTheme(darkTheme = darkTheme, content = content)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
