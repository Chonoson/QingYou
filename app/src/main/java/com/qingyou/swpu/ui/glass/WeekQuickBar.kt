package com.qingyou.swpu.ui.glass

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/** 触控板式滑动手感：手指横移这段距离 = 前进/后退 1 周。 */
internal val QuickWeekSwipeStep = 28.dp

/** 长按快调条的共享状态：外壳的长按直拖与条内触控板都写同一份值。 */
@Stable
internal class WeekQuickBarState {
    var value by mutableFloatStateOf(1f)
    var dragging by mutableStateOf(false)
    var interactions by mutableIntStateOf(0)
    var moved by mutableStateOf(false)
}

/**
 * 底栏长按后的周次快调条：玻璃胶囊随 [morph] 从底栏宽度拉长为长条。
 * 整条当作触控板：左右滑动按幅度（[QuickWeekSwipeStep]）调周；内部滑块只展示进度。
 * 拖动中不计时；一次滑动结束后 450ms 收起，从未交互则 4.5s 后收起。
 */
@Composable
internal fun WeekQuickBar(
    weekCount: Int,
    state: WeekQuickBarState,
    thisWeek: Int,
    morph: () -> Float,
    initialWidth: Dp,
    expandedWidth: Dp,
    bottomPadding: Dp,
    backdrop: Backdrop,
    onWeekCommit: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = morph()
    val width = initialWidth + (expandedWidth - initialWidth) * progress
    val shape = remember {
        GlassShape(CornerSize(50), CornerSize(50), CornerSize(50), CornerSize(50))
    }
    val material = GlassNavigationBarDefaults.material()
    val isDark = isSystemInDarkTheme()
    // 进度滑块折射条自身的中性底色：不把页面课卡颜色吸进滑块
    val knobBackdrop = rememberCanvasBackdrop {
        drawRect(if (isDark) Color(0xFF121212) else Color(0xFFFAFAFA))
    }
    // 阴影/模糊画在节点边界外：离屏层必须留出余量，否则打开时影子被裁、落层才出现
    val layerOutsets = remember {
        val reach = 26.dp
        LayerOutsets(left = reach, top = reach, right = reach, bottom = reach)
    }

    LaunchedEffect(state.dragging, state.interactions) {
        if (!state.dragging) {
            delay(if (state.interactions == 0) 4500 else 450)
            onClose()
        }
    }

    val week = state.value.roundToInt().coerceIn(1, weekCount)
    val atThisWeek = thisWeek in 1..weekCount && week == thisWeek
    Box(
        modifier
            .width(width)
            .padding(bottom = bottomPadding)
            .height(GlassNavigationBarDefaults.Height)
            .graphicsLayer {
                outsets = layerOutsets
                alpha = progress.coerceIn(0f, 1f)
            }
            .glassPanel(
                backdrop = backdrop,
                shape = shape,
                material = material,
                stroke = GlassNavigationBarDefaults.stroke(),
                shadow = GlassShadows.Float,
                shading = false,
            )
            // 触控板：整条胶囊都能横滑，滑块本身不接收手势
            .pointerInput(weekCount) {
                val stepPx = QuickWeekSwipeStep.toPx()
                detectHorizontalDragGestures(
                    onDragStart = {
                        state.dragging = true
                        state.moved = false
                    },
                    onDragEnd = {
                        state.dragging = false
                        onWeekCommit(state.value.roundToInt().coerceIn(1, weekCount))
                        if (state.moved) state.interactions++
                    },
                    onDragCancel = {
                        state.dragging = false
                        if (state.moved) state.interactions++
                    },
                ) { change, dragAmount ->
                    change.consume()
                    val prev = state.value.roundToInt()
                    state.value = (state.value + dragAmount / stepPx)
                        .coerceIn(1f, weekCount.toFloat())
                    state.moved = true
                    val next = state.value.roundToInt()
                    if (next != prev) {
                        Haptics.tick()
                        // 实时上报，课表页合并后跟着翻周
                        onWeekCommit(next)
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "第 $week 周",
                Modifier.widthIn(min = 64.dp),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                // 位于真实当前周时，周次标签标红
                color = if (atThisWeek) {
                    MiuixTheme.colorScheme.error
                } else {
                    MiuixTheme.colorScheme.onBackground
                },
                maxLines = 1,
            )
            Spacer(Modifier.width(14.dp))
            LiquidSlider(
                value = { state.value },
                onValueChange = {},
                valueRange = 1f..weekCount.toFloat(),
                visibilityThreshold = 0.01f,
                backdrop = knobBackdrop,
                interactive = false,
                modifier = Modifier.weight(1f),
            )
        }
    }
}