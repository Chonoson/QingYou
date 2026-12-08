package com.qingyou.swpu.ui.glass

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.qingyou.swpu.ui.theme.appCardBase
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.BackdropPipeline
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.textureBlurEffect
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.utils.PressFeedbackType

/**
 * 考试/成绩长卡与登录输入卡共用的磨砂玻璃管线：textureBlur 同款效果
 * （60dp 模糊 + 颜色混合层），但允许超长元素单遍直绘 —— textureBlur 默认
 * 要求离屏合成，元素高度超过 Miuix 的 4096px 纹理上限后表面会按 4096px
 * 分块回放，成绩长卡的接缝在卡内是一条可见横线。登录卡尺寸远小于该阈值，
 * 直绘同样安全，两边共用保证观感一致。
 */
internal data class CardGlassPipeline(
    override val shape: Shape,
    private val colors: BlurColors,
    private val blurRadius: Float = 60f,
) : BackdropPipeline {
    override fun configureEffects(scope: BackdropEffectScope) {
        scope.textureBlurEffect(blurRadiusX = blurRadius, blurRadiusY = blurRadius, colors = colors)
    }

    override fun requiresOffscreenCompositing(size: Size, density: Density): Boolean = false
}

/**
 * 页面长卡（考试/成绩/搜索结果）：卡面透明，对「只有背景」的采样源
 * （[LocalPageBackgroundBackdrop]：页面底色 + 壁纸 + 压暗）做磨砂 —— 圆角内
 * 重度模糊 + 颜色混合层；着色器不可用时退回不透明实色卡。
 * [onClick] 非空时仍可点击，但不做按压缩放（成绩/搜索卡片面积大，内凹观感突兀，
 * 用户要求整体去掉按压反馈）。
 */
@Composable
internal fun PageGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    onClick: (() -> Unit)? = null,
    pressFeedbackType: PressFeedbackType = PressFeedbackType.None,
    showIndication: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val pageBg = LocalPageBackgroundBackdrop.current
    val bgBackdrop = remember(pageBg) { pageBg?.let { KyantMiuixBackdrop(it) } }
    val glass = bgBackdrop != null && isRuntimeShaderSupported()
    val blurColors = rememberCardBlurColors()
    val pipeline = remember(shape, blurColors) { CardGlassPipeline(shape, blurColors) }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (glass) {
                    Modifier.drawBackdrop(backdrop = bgBackdrop!!, pipeline = pipeline)
                } else {
                    Modifier
                },
            ),
        cornerRadius = cornerRadius,
        insideMargin = PaddingValues(0.dp),
        colors = CardDefaults.defaultColors(
            color = if (glass) Color.Transparent else appCardBase(),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        onClick = onClick,
        pressFeedbackType = pressFeedbackType,
        showIndication = showIndication,
        content = content,
    )
}

/**
 * 卡面混合色（Nexio「关于应用」配方）：深色先压一层黑 SrcOver 再叠
 * Luminosity/PlusDarker；浅色用 Overlay 蓝 + HardLight 白拉回局部对比度。
 */
@Composable
internal fun rememberCardBlurColors(): BlurColors {
    val dark = isSystemInDarkTheme()
    val blendEntries = remember(dark) {
        if (dark) {
            listOf(
                BlendColorEntry(Color.Black.copy(alpha = 0.42f), BlurBlendMode.SrcOver),
                BlendColorEntry(Color(0x4DA9A9A9), BlurBlendMode.Luminosity),
                BlendColorEntry(Color(0x1A9C9C9C), BlurBlendMode.PlusDarker),
            )
        } else {
            listOf(
                BlendColorEntry(Color(0x340034F9), BlurBlendMode.Overlay),
                BlendColorEntry(Color(0xB3FFFFFF), BlurBlendMode.HardLight),
            )
        }
    }
    return BlurDefaults.blurColors(blendColors = blendEntries)
}