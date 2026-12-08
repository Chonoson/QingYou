package com.qingyou.swpu.ui.glass

import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Density
import com.kyant.backdrop.Backdrop
import top.yukonga.miuix.kmp.blur.Backdrop as MiuixBackdrop

/**
 * 把 AppScreen 的 kyant 捕获层适配成 Miuix 玻璃组件可采样的 Backdrop。
 * 位置语义一致（按消费方布局坐标平移录制层），但 Miuix 会按 downscaleFactor
 * 把采样记录到 1/n 分辨率的层里：必须在转发时补上同样的缩小变换，
 * 否则内容会以错误比例/偏移落进弹层（折射错位）。
 */
@Stable
class KyantMiuixBackdrop(
    private val source: Backdrop,
) : MiuixBackdrop {
    override val isCoordinatesDependent: Boolean get() = source.isCoordinatesDependent

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
        downscaleFactor: Float,
    ) {
        val draw: DrawScope.() -> Unit = {
            with(source) {
                this@drawBackdrop.drawBackdrop(density, coordinates, layerBlock ?: {})
            }
        }
        if (downscaleFactor > 1f) {
            val inv = 1f / downscaleFactor
            scale(inv, inv, Offset.Zero) { draw() }
        } else {
            draw()
        }
    }
}

/**
 * 叠加两个 kyant Backdrop：先画 [bottom]（程序化背景三层），再画 [top]（列表内容捕获，
 * 透明底）。壁纸画在页面外层时页面内的捕获层没有壁纸像素，用它补齐背景后，
 * 顶栏玻璃在壁纸模式下也能折射滚动内容。
 */
@Stable
class LayeredBackdrop(
    private val bottom: Backdrop,
    private val top: Backdrop,
) : Backdrop {
    override val isCoordinatesDependent: Boolean
        get() = bottom.isCoordinatesDependent || top.isCoordinatesDependent

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
    ) {
        with(bottom) { drawBackdrop(density, coordinates, layerBlock) }
        with(top) { drawBackdrop(density, coordinates, layerBlock) }
    }
}

/** Miuix 玻璃组件（更多按钮 / 弹层）的场景采样源。 */
val LocalMiuixBackdrop = staticCompositionLocalOf<MiuixBackdrop?> { null }

/** 页面底色 + 壁纸 + 压暗遮罩的合规采样源（不含任何玻璃表面）。 */
val LocalPageBackgroundBackdrop = staticCompositionLocalOf<Backdrop?> { null }