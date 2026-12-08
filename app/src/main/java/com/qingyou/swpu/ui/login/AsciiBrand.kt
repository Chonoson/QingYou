package com.qingyou.swpu.ui.login

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Typeface
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/** 密度字符梯度，参照 living-ascii 的 5×7 字形表：内部重字，边缘渐稀 */
private val HEAVY_GLYPHS = "#@*#*@"
private val MID_GLYPHS = "#+=*o"
private val LIGHT_GLYPHS = "=o:."

/** 字符网格单元边长（dp），固定不随字标缩放，纹理密度保持一致 */
private const val CELL_DP = 3.4f

/** GZMTU 宽 = 输入框宽；VIEW 镂空长条宽 = 输入框宽 × 1/2 */
private const val ART_WIDTH_FRACTION = 1f
private const val BAR_WIDTH_FRACTION = 0.5f
private val BAR_HEIGHT = 42.dp
private val BAR_TEXT_SIZE = 28.dp
private val BAR_TEXT_PAD = 13.dp

private class AsciiCell(
    val x: Float,
    val y: Float,
    val angle: Float,
    val phase: Float,
    val appearAt: Float,
    val jitterX: Float,
    val jitterY: Float,
    val poolIndex: Int,
    var glyph: Char,
)

private class AsciiArt(
    val cells: Array<AsciiCell>,
    val mask: Bitmap,
    val widthPx: Float,
    val heightPx: Float,
    val cellPx: Float,
)

/**
 * MiSans Latin VF 使用说明（许可义务）：
 * - 字体文件保持未修改，仅通过可变字重轴（wght）在运行时取不同字重，不构成改编或二次开发；
 * - 字体不单独对外分发或售卖，仅作为本应用界面的一部分随应用分发；
 * - 依 MiSans 许可要求，应用内「设置 → 开源许可」与 assets/fonts/LICENSE.txt 均特别注明
 *   使用了 MiSans 字体（版权归小米科技有限责任公司）。
 */
@Composable
private fun rememberMiSans(weight: Int): Typeface {
    val ctx = LocalContext.current
    return remember(weight) {
        runCatching {
            // Typeface.create 的 weight 对 variable font 只做"best effort"，不可靠；
            // Builder + fontVariationSettings 才会真正把 wght 轴设上去
            Typeface.Builder(ctx.assets, "fonts/MiSansLatinVF.ttf")
                .setFontVariationSettings("'wght' $weight")
                .build()
        }.getOrDefault(Typeface.DEFAULT)
    }
}

/**
 * 从掩码位图采样出 ASCII 网格。wordMode 用覆盖率平滑分档让字形边缘渐稀；
 * 长条模式只保留近乎实心的单元，让镂空字样干净地露出来。
 */
private fun buildArt(
    mask: Bitmap,
    cellPx: Float,
    seed: Int,
    wordMode: Boolean,
): AsciiArt? {
    val bmpW = mask.width
    val bmpH = mask.height
    if (bmpW <= 0 || bmpH <= 0) return null
    val alpha = IntArray(bmpW * bmpH)
    mask.getPixels(alpha, 0, bmpW, 0, 0, bmpW, bmpH)

    val cols = ceil(bmpW / cellPx).toInt()
    val rows = max(ceil(bmpH / cellPx).toInt(), 1)
    val cells = ArrayList<AsciiCell>((cols * rows) * 2 / 3)
    val rnd = Random(seed)
    for (row in 0 until rows) {
        for (col in 0 until cols) {
            val x0 = (col * cellPx).toInt()
            val y0 = (row * cellPx).toInt()
            val x1 = minOf((x0 + cellPx).toInt(), bmpW - 1)
            val y1 = minOf((y0 + cellPx).toInt(), bmpH - 1)
            if (x1 <= x0 || y1 <= y0) continue
            var sum = 0L
            var n = 0
            var yy = y0
            while (yy < y1) {
                var xx = x0
                while (xx < x1) {
                    sum += (alpha[yy * bmpW + xx] ushr 24)
                    n++
                    xx += 2
                }
                yy += 2
            }
            if (n == 0) continue
            val coverage = sum / n / 255f
            if (wordMode) {
                if (coverage < 0.42f) continue
            } else {
                if (coverage < 0.86f) continue
            }
            val cx = (col + 0.5f) * cellPx
            val cy = (row + 0.5f) * cellPx
            // 平滑噪声给基础倾角，避免纯随机的毛刺感
            val angle = 0.14f * sin(cx * 0.045f + cy * 0.07f) +
                0.07f * sin(cx * 0.013f - cy * 0.021f + 2.1f)
            val poolIndex = if (wordMode) {
                // 内部按平滑噪声成簇地混合重/中字，笔画边缘渐稀
                val tuft = 0.6f * sin(cx * 0.031f + cy * 0.043f) +
                    0.4f * sin(cx * 0.011f - cy * 0.017f + 1.7f)
                when {
                    coverage < 0.59f -> 2
                    tuft > 0.1f -> 0
                    else -> 1
                }
            } else {
                if (coverage >= 0.95f) 0 else 1
            }
            val pool = when (poolIndex) {
                0 -> HEAVY_GLYPHS
                1 -> MID_GLYPHS
                else -> LIGHT_GLYPHS
            }
            cells += AsciiCell(
                x = cx,
                y = cy,
                angle = angle,
                phase = cx * 0.02f + cy * 0.03f + rnd.nextFloat() * 0.35f,
                appearAt = (col.toFloat() / cols) * 420f + rnd.nextFloat() * 200f,
                jitterX = (rnd.nextFloat() - 0.5f) * cellPx * 0.12f,
                jitterY = (rnd.nextFloat() - 0.5f) * cellPx * 0.12f,
                poolIndex = poolIndex,
                glyph = pool[rnd.nextInt(pool.length)],
            )
        }
    }
    val widthPx = minOf(cols * cellPx, bmpW.toFloat())
    val heightPx = minOf(rows * cellPx, bmpH.toFloat())
    return AsciiArt(cells.toTypedArray(), mask, widthPx, heightPx, cellPx)
}

/** 用 MiSans 最粗字重把词光栅化成掩码 */
private fun buildWordMask(word: String, widthPx: Float, typeface: Typeface): Bitmap? {
    val probe = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        textSize = 200f
    }
    val bounds = android.graphics.Rect()
    probe.getTextBounds(word, 0, word.length, bounds)
    if (bounds.width() <= 0) return null
    probe.textSize = 200f * widthPx / bounds.width()
    probe.getTextBounds(word, 0, word.length, bounds)
    val bmpW = max(ceil(widthPx).toInt(), 1)
    val bmpH = max(ceil(bounds.height().toFloat()).toInt(), 1)
    val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
    Canvas(bmp).drawText(word, -bounds.left.toFloat(), -bounds.top.toFloat(), probe)
    return bmp
}

/** 实心长条掩码，VIEW 字样从条上镂空 */
private fun buildBarMask(
    word: String,
    widthPx: Int,
    heightPx: Int,
    typeface: Typeface,
    textSizePx: Float,
    textPadPx: Float,
): Bitmap? {
    if (widthPx <= 0 || heightPx <= 0) return null
    val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(android.graphics.Color.WHITE)
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        textSize = textSizePx
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }
    val fm = textPaint.fontMetrics
    val baseline = heightPx / 2f - (fm.ascent + fm.descent) / 2f
    canvas.drawText(word, textPadPx, baseline, textPaint)
    return bmp
}

/**
 * 渲染 ASCII 字符场：可选的淡底用掩码位图本身，上面铺一层随横向"风"摆动的
 * MiSans 字符，偶尔换字，让字形"活着"。inkAlpha 控制字符通透度。
 */
@Composable
private fun AsciiField(art: AsciiArt?, ink: Color, underlay: Float, inkAlpha: Float) {
    if (art == null) return
    val density = LocalDensity.current
    val glyphTypeface = rememberMiSans(700)
    var time by remember(art) { mutableFloatStateOf(0f) }
    val paint = remember(art, glyphTypeface, ink) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = glyphTypeface
            textSize = art.cellPx * 1.3f
            textAlign = Paint.Align.CENTER
            color = ink.toArgb()
        }
    }
    val fm = remember(paint) { paint.fontMetrics }
    val maskPaint = remember(art, ink) {
        Paint(Paint.FILTER_BITMAP_FLAG).apply {
            // drawBitmap 不吃 Paint.color，需用 ColorFilter 把掩码染成墨色
            colorFilter = PorterDuffColorFilter(ink.toArgb(), PorterDuff.Mode.SRC_IN)
        }
    }
    LaunchedEffect(art) {
        val rnd = Random(7)
        while (true) {
            delay(75L)
            time += 0.075f
            repeat(2) {
                val cell = art.cells[rnd.nextInt(art.cells.size)]
                val pool = when (cell.poolIndex) {
                    0 -> HEAVY_GLYPHS
                    1 -> MID_GLYPHS
                    else -> LIGHT_GLYPHS
                }
                cell.glyph = pool[rnd.nextInt(pool.length)]
            }
        }
    }
    ComposeCanvas(
        Modifier
            .width(with(density) { art.widthPx.toDp() })
            .height(with(density) { art.heightPx.toDp() }),
    ) {
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            val t = time
            val gust = 0.55f + 0.45f * sin(t * 0.42f + 1.1f)
            val elapsedMs = t * 1000f
            maskPaint.alpha = ((elapsedMs / 320f).coerceIn(0f, 1f) * underlay * 255f).toInt()
            nc.drawBitmap(art.mask, 0f, 0f, maskPaint)
            val one = CharArray(1)
            for (c in art.cells) {
                val a = ((elapsedMs - c.appearAt) / 180f).coerceIn(0f, 1f)
                if (a <= 0f) continue
                val sway = (c.angle + 0.09f * gust * sin(t * 1.15f + c.phase * 6.28f)) *
                    (180f / PI.toFloat())
                val bob = art.cellPx * 0.07f * sin(t * 0.9f + c.phase * 6.28f + 1.3f)
                nc.save()
                nc.translate(c.x + c.jitterX, c.y + c.jitterY + bob)
                nc.rotate(sway)
                paint.alpha = (a * inkAlpha * 255).toInt()
                one[0] = c.glyph
                nc.drawText(one, 0, 1, 0f, -(fm.ascent + fm.descent) / 2f, paint)
                nc.restore()
            }
        }
    }
}

/** GZMTU：MiSans 最粗字形打底、ASCII 字符场填充的词标，宽度铺满输入框 */
@Composable
private fun AsciiWordmark(word: String, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val ink = MaterialTheme.colorScheme.onSurface
    val heavy = rememberMiSans(700)
    val cellPx = with(density) { CELL_DP.dp.toPx() }
    BoxWithConstraints(modifier) {
        val widthPx = with(density) { maxWidth.toPx() }
        val art = remember(word, widthPx, heavy, cellPx) {
            buildWordMask(word, widthPx, heavy)?.let {
                buildArt(it, cellPx, word.hashCode() * 31 + widthPx.toInt(), wordMode = true)
            }
        }
        AsciiField(art, ink, underlay = 0f, inkAlpha = 0.65f)
    }
}

/** VIEW：实体长条从 MiSans 常规字重的字样中镂空，条身同样由 ASCII 字符场拼成 */
@Composable
private fun AsciiKnockoutBar(word: String, ink: Color, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val regular = rememberMiSans(400)
    val cellPx = with(density) { CELL_DP.dp.toPx() }
    BoxWithConstraints(modifier) {
        val widthPx = with(density) { maxWidth.toPx() }.toInt()
        val heightPx = with(density) { maxHeight.toPx() }.toInt()
        val textSizePx = with(density) { BAR_TEXT_SIZE.toPx() }
        val padPx = with(density) { BAR_TEXT_PAD.toPx() }
        val art = remember(word, widthPx, heightPx, regular, cellPx, textSizePx, padPx) {
            buildBarMask(word, widthPx, heightPx, regular, textSizePx, padPx)
                ?.let { buildArt(it, cellPx, word.hashCode() * 31 + heightPx, wordMode = false) }
        }
        AsciiField(art, ink, underlay = 0.32f, inkAlpha = 0.65f)
    }
}

/**
 * 登录页上半部的品牌字标：MiSans 最粗字形打底、ASCII 字符场填充的 SWPU（与输入框等宽），
 * 下方是 ASCII 拼成的实体长条，QINGYOU 字样镂空其中；均与主卡同左缘。
 */
@Composable
internal fun BrandLockup(modifier: Modifier = Modifier) {
    val accent = if (isSystemInDarkTheme()) Color(0xFF9FD2F0) else Color(0xFF1F5680)
    BoxWithConstraints(modifier) {
        val containerWidth = maxWidth
        Column {
            AsciiWordmark("SWPU", Modifier.width(containerWidth * ART_WIDTH_FRACTION))
            Spacer(Modifier.height(14.dp))
            AsciiKnockoutBar(
                word = "QINGYOU",
                ink = accent,
                modifier = Modifier
                    .width((containerWidth * 0.68f))
                    .height(BAR_HEIGHT),
            )
        }
    }
}