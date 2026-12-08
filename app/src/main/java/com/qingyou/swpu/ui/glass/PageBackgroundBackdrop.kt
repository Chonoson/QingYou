package com.qingyou.swpu.ui.glass

import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.kyant.backdrop.Backdrop
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 页面内玻璃（顶栏「更多」等）的采样源：按窗口坐标现画
 * 【不透明底色 → 壁纸 Crop → 黑色压暗】三层，与 AppScreen 背板同构。
 * 它不是捕获层，页面内的玻璃可以安全采样，且采样区带真实背景——
 * 玻璃材质（Luminosity/SoftLight 等）才能按深浅色正确显色。
 *
 * [wallpaper] 传入的应是**展示用壁纸**（[com.qingyou.swpu.ui.wallpaper.Wallpaper.displayBitmap]，
 * 已按模糊设置预烘）：程序化绘制与页面共用同一张图，玻璃里的壁纸模糊才与页面一致。
 */
@Stable
class PageBackgroundBackdrop(
    private val windowSizePx: IntSize,
    private val baseColor: () -> Color,
    private val wallpaper: () -> ImageBitmap?,
    private val dim: () -> Float,
) : Backdrop {
    override val isCoordinatesDependent: Boolean = true

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
    ) {
        val pos = coordinates?.takeIf { it.isAttached }?.positionInWindow() ?: Offset.Zero
        translate(-pos.x, -pos.y) {
            val w = windowSizePx.width.toFloat()
            val h = windowSizePx.height.toFloat()
            if (w <= 0f || h <= 0f) return@translate
            drawRect(baseColor(), topLeft = Offset.Zero, size = Size(w, h))
            val bmp = wallpaper()
            if (bmp != null) {
                drawWallpaperCrop(bmp, windowSizePx.width, windowSizePx.height)
                drawRect(Color.Black.copy(alpha = dim()), topLeft = Offset.Zero, size = Size(w, h))
            }
        }
    }

    /** 与 ContentScale.Crop 同口径取源区，铺满整个窗口。 */
    private fun DrawScope.drawWallpaperCrop(bmp: ImageBitmap, dstW: Int, dstH: Int) {
        if (dstW <= 0 || dstH <= 0) return
        val bw = bmp.width.toFloat()
        val bh = bmp.height.toFloat()
        if (bw <= 0f || bh <= 0f) return
        val scale = max(dstW / bw, dstH / bh)
        val srcW = (dstW / scale).coerceAtMost(bw)
        val srcH = (dstH / scale).coerceAtMost(bh)
        val srcX = ((bw - srcW) / 2f).roundToInt().coerceIn(0, bmp.width - 1)
        val srcY = ((bh - srcH) / 2f).roundToInt().coerceIn(0, bmp.height - 1)
        drawImage(
            image = bmp,
            srcOffset = IntOffset(srcX, srcY),
            srcSize = IntSize(
                srcW.roundToInt().coerceIn(1, bmp.width - srcX),
                srcH.roundToInt().coerceIn(1, bmp.height - srcY),
            ),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(dstW, dstH),
            filterQuality = FilterQuality.Low,
        )
    }
}