package com.qingyou.swpu.ui.glass

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glass
import top.yukonga.miuix.kmp.glass.glassShadow
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassShadows

/**
 * 底栏「同步中」指示：完全复刻搜索圆钮的材质配方（Miuix GlassIconButton 同款：
 * puredThinGlass 材质 + forTheme 描边 + Regular 阴影 + 半圆角玻璃形），
 * 只把图标换成持续旋转的 Loop、去掉点击与按压反馈。
 * 它占据搜索入口在底栏尾部的位置，接力时读作「搜索键变身进度键」。
 */
@Composable
internal fun SyncSpinnerButton(
    size: Dp,
    tint: Color,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
) {
    val shape = remember(size) { GlassShape(size / 2) }
    val material = GlassTopAppBarDefaults.buttonMaterial()
    val stroke = GlassTopAppBarDefaults.buttonStroke()
    val spin = rememberInfiniteTransition(label = "syncSpinner")
    val angle by spin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
        label = "syncSpinnerAngle",
    )
    Box(
        modifier
            .size(size)
            .glassShadow(shape, GlassShadows.Regular)
            .glass(
                backdrop = backdrop,
                shape = shape,
                style = GlassDefaults.Style,
                material = material,
                stroke = { stroke },
                shading = false,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.Loop,
            "同步中",
            Modifier.size(24.dp).rotate(angle),
            tint = tint,
        )
    }
}