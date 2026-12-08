/*
 * 派生自 NexioUI 的动态背景组件（https://github.com/HaoZai000/NexioUI），
 * Copyright 2026 HaoZai000，以 Apache License 2.0 授权。背景绘制管线移植自
 * BgEffectBackground / BgEffectPainter / BgEffectConfig / BgEffectModifier，
 * AGSL 片段取自 OS3BgFrag；已按本项目需要修改（包名、miuix RuntimeShader 适配、
 * 品牌蓝配色与预设）。NexioUI 的 NOTICE 文本随仓库 third_party/NexioUI-NOTICE.txt
 * 提供，应用内署名见「设置 → 开源许可」。
 */
package com.qingyou.swpu.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.material.RuntimeShader
import top.yukonga.miuix.kmp.material.asBrush
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

/**
 * OS3 风格动态流光背景（对齐 Nexio「关于应用」）：不透明底色之上铺一层 AGSL
 * 光点流沙——4 个彩色光点按 sin/cos 漂移，3 组配色按 5–8 秒周期弹簧过渡，
 * Perlin 噪声做去饱和/提亮与抖动。60fps 的 withFrameNanos 循环只
 * `invalidateDraw()` 更新 uniform，不触发重组；[playing] 关闭时只画静态一帧。
 *
 * 配色改用应用图标的两处蓝色：深蓝 0x3A8DCC + 浅蓝 0xB8E2F5（浅色再掺近白
 * 过渡色保持文字可读，深色取低明度深蓝）。
 */
@Composable
fun DynamicGradientBackground(
    isDark: Boolean,
    surface: Color,
    modifier: Modifier = Modifier,
    playing: Boolean = true,
) {
    val supported = remember { isRuntimeShaderSupported() }
    if (!supported) {
        // 无 RuntimeShader（API < 33）时退回纯色底，观感与旧版一致
        Box(modifier.background(surface))
        return
    }
    val painter = remember { DynamicBgPainter() }
    val preset = remember(isDark) { if (isDark) DARK_PRESET else LIGHT_PRESET }
    val colorStage = remember { Animatable(0f) }

    LaunchedEffect(playing, preset) {
        if (!playing) return@LaunchedEffect
        var targetStage = floor(colorStage.value) + 1f
        while (isActive) {
            delay((preset.colorInterpPeriod * 500).toLong().milliseconds)
            colorStage.animateTo(
                targetValue = targetStage,
                animationSpec = spring(dampingRatio = 0.9f, stiffness = 35f),
            )
            targetStage += 1f
        }
    }

    Box(
        modifier.dynamicBgDraw(
            painter = painter,
            preset = preset,
            surface = surface,
            playing = playing,
            colorStage = { colorStage.value },
        ),
    )
}

// ---- AGSL 片段（源自 NexioUI OS3BgFrag） ----

private const val OS3_BG_FRAG = """
    uniform vec2 uResolution;
    uniform float uAnimTime;
    uniform vec4 uBound;
    uniform float uTranslateY;
    uniform vec3 uPoints[4];
    uniform vec2 uPointsAnim[4];
    uniform vec4 uColors[4];
    uniform float uAlphaMulti;
    uniform float uNoiseScale;
    uniform float uPointRadiusMulti;
    uniform float uSaturateOffset;
    uniform float uLightOffset;

    vec3 rgb2hsv(vec3 c) {
        vec4 K = vec4(0.0, -1.0 / 3.0, 2.0 / 3.0, -1.0);
        vec4 p = mix(vec4(c.bg, K.wz), vec4(c.gb, K.xy), step(c.b, c.g));
        vec4 q = mix(vec4(p.xyw, c.r), vec4(c.r, p.yzx), step(p.x, c.r));
        float d = q.x - min(q.w, q.y);
        float e = 1.0e-10;
        return vec3(abs(q.z + (q.w - q.y) / (6.0 * d + e)), d / (q.x + e), q.x);
    }

    vec3 hsv2rgb(vec3 c) {
        vec4 K = vec4(1.0, 2.0 / 3.0, 1.0 / 3.0, 3.0);
        vec3 p = abs(fract(c.xxx + K.xyz) * 6.0 - K.www);
        return c.z * mix(K.xxx, clamp(p - K.xxx, 0.0, 1.0), c.y);
    }

    float hash(vec2 p) {
        vec3 p3 = fract(vec3(p.xyx) * 0.13);
        p3 += dot(p3, p3.yzx + 3.333);
        return fract((p3.x + p3.y) * p3.z);
    }

    float perlin(vec2 x) {
        vec2 i = floor(x); vec2 f = fract(x);

        float a = hash(i); float b = hash(i + vec2(1.0, 0.0));
        float c = hash(i + vec2(0.0, 1.0)); float d = hash(i + vec2(1.0, 1.0));

        vec2 u = f * f * (3.0 - 2.0 * f);
        return mix(a, b, u.x) + (c - a) * u.y * (1.0 - u.x) + (d - b) * u.x * u.y;
    }

    float gradientNoise(in vec2 uv) {
        return fract(52.9829189 * fract(dot(uv, vec2(0.06711056, 0.00583715))));
    }

    vec4 main(vec2 fragCoord){
        vec2 vUv = fragCoord/uResolution;
        vUv.y = 1.0-vUv.y;
        vec2 uv = vUv;
        uv -= vec2(0., uTranslateY);
        uv.xy -= uBound.xy;
        uv.xy /= uBound.zw;

        vec4 color = vec4(0.0);
        float noiseValue = perlin(vUv * uNoiseScale + vec2(-uAnimTime, -uAnimTime));

        for (int i = 0; i < 4; i++){
            vec4 pointColor = uColors[i];
            pointColor.rgb *= pointColor.a;
            vec2 point = uPointsAnim[i];
            float rad = uPoints[i].z * uPointRadiusMulti;

            float d = distance(uv, point);
            float pct = smoothstep(rad, 0., d);
            color.rgb = mix(color.rgb, pointColor.rgb, pct);
            color.a = mix(color.a, pointColor.a, pct);
        }

        float oppositeNoise = smoothstep(0., 1., noiseValue);
        color.rgb /= color.a;
        vec3 hsv = rgb2hsv(color.rgb);
        hsv.y = mix(hsv.y, 0.0, oppositeNoise * uSaturateOffset);
        color.rgb = hsv2rgb(hsv);
        color.rgb += oppositeNoise * uLightOffset;

        color.a = clamp(color.a, 0., 1.);
        color.a *= uAlphaMulti;

        color += (10.0 / 255.0) * gradientNoise(fragCoord.xy) - (5.0 / 255.0);
        return vec4(color.rgb * color.a, color.a);
    }
"""

// ---- 配色预设（品牌双蓝：#3A8DCC / #B8E2F5） ----

/** 一套流光配色：4 个光点（x, y, 半径）+ 3 组轮换颜色（每组 4 色 × RGBA）。 */
private class DynamicBgPreset(
    val points: FloatArray,
    val colors1: FloatArray,
    val colors2: FloatArray,
    val colors3: FloatArray,
    val colorInterpPeriod: Float,
    val lightOffset: Float,
    val saturateOffset: Float,
    val pointOffset: Float,
)

private fun rgba(hex: Int, a: Float): FloatArray = floatArrayOf(
    ((hex shr 16) and 0xFF) / 255f,
    ((hex shr 8) and 0xFF) / 255f,
    (hex and 0xFF) / 255f,
    a,
)

private val BG_POINTS = floatArrayOf(
    0.8f, 0.2f, 1.0f,
    0.8f, 0.9f, 1.0f,
    0.2f, 0.9f, 1.0f,
    0.2f, 0.2f, 1.0f,
)

private val LIGHT_PRESET = DynamicBgPreset(
    points = BG_POINTS,
    colors1 = rgba(0x3A8DCC, 0.55f) + rgba(0xB8E2F5, 1f) + rgba(0x8FC7EA, 1f) + rgba(0xE3F2FB, 1f),
    colors2 = rgba(0xB8E2F5, 1f) + rgba(0x3A8DCC, 0.35f) + rgba(0xD9EEFA, 1f) + rgba(0x6FB0DF, 0.9f),
    colors3 = rgba(0x9FD2F0, 1f) + rgba(0x4E9AD2, 0.5f) + rgba(0xEAF6FC, 1f) + rgba(0xB8E2F5, 0.9f),
    colorInterpPeriod = 6.0f,
    lightOffset = 0.05f,
    saturateOffset = 0.18f,
    pointOffset = 0.22f,
)

private val DARK_PRESET = DynamicBgPreset(
    points = BG_POINTS,
    colors1 = rgba(0x163E6E, 0.55f) + rgba(0x3A8DCC, 0.25f) + rgba(0x0D2444, 0.65f) + rgba(0x245C9C, 0.5f),
    colors2 = rgba(0x0F2C52, 0.6f) + rgba(0x4E9AD2, 0.22f) + rgba(0x1B3E66, 0.55f) + rgba(0x0A1A30, 0.7f),
    colors3 = rgba(0x2C6499, 0.35f) + rgba(0x0E2036, 0.65f) + rgba(0x57A3D9, 0.22f) + rgba(0x142E52, 0.6f),
    colorInterpPeriod = 8.0f,
    lightOffset = 0.0f,
    saturateOffset = 0.15f,
    pointOffset = 0.4f,
)

// ---- 画笔与绘制节点 ----

/** uniform 更新器：按输入身份缓存，避免逐帧重复 setFloatUniform。 */
private class DynamicBgPainter {

    val runtimeShader: RuntimeShader = RuntimeShader(OS3_BG_FRAG).also {
        it.setFloatUniform("uTranslateY", 0f)
        it.setFloatUniform("uNoiseScale", 1.5f)
        it.setFloatUniform("uPointRadiusMulti", 1f)
        it.setFloatUniform("uAlphaMulti", 1f)
    }

    val brush: Brush = runtimeShader.asBrush()

    private val resolution = FloatArray(2)
    private val bound = FloatArray(4)
    private val colorsBuffer = FloatArray(16)
    private val pointsAnimBuffer = FloatArray(8)

    private var animTime = Float.NaN
    private var appliedPreset: DynamicBgPreset? = null
    private var cachedBoundDrawHeight = Float.NaN
    private var cachedBoundTotalHeight = Float.NaN
    private var cachedBoundTotalWidth = Float.NaN
    private var cachedColorStage = Float.NaN
    private var cachedColorsPreset: DynamicBgPreset? = null
    private var cachedPointsAnimTime = Float.NaN
    private var cachedPointsAnimPreset: DynamicBgPreset? = null

    fun updateResolution(width: Float, height: Float) {
        if (resolution[0] == width && resolution[1] == height) return
        resolution[0] = width
        resolution[1] = height
        runtimeShader.setFloatUniform("uResolution", resolution)
    }

    fun updateAnimTime(time: Float) {
        if (animTime == time) return
        animTime = time
        runtimeShader.setFloatUniform("uAnimTime", animTime)
    }

    fun updatePointsAnim(time: Float, preset: DynamicBgPreset) {
        if (cachedPointsAnimTime == time && cachedPointsAnimPreset === preset) return
        val offset = preset.pointOffset
        for (i in 0 until 4) {
            val srcX = preset.points[i * 3]
            val srcY = preset.points[i * 3 + 1]
            val animX = srcX + sin(time + srcY) * offset
            val animY = srcY + cos(time + animX) * offset
            pointsAnimBuffer[i * 2] = animX
            pointsAnimBuffer[i * 2 + 1] = animY
        }
        runtimeShader.setFloatUniform("uPointsAnim", pointsAnimBuffer)
        cachedPointsAnimTime = time
        cachedPointsAnimPreset = preset
    }

    fun updateColors(preset: DynamicBgPreset, stage: Float) {
        if (cachedColorsPreset === preset && cachedColorStage == stage) return
        val base = stage.toInt()
        val fraction = stage - base
        val start = colorsForCycleIndex(preset, base)
        val end = colorsForCycleIndex(preset, base + 1)
        for (i in 0 until 16) {
            colorsBuffer[i] = start[i] + (end[i] - start[i]) * fraction
        }
        runtimeShader.setFloatUniform("uColors", colorsBuffer)
        cachedColorsPreset = preset
        cachedColorStage = stage
    }

    private fun colorsForCycleIndex(preset: DynamicBgPreset, index: Int): FloatArray = when (index.mod(4)) {
        1 -> preset.colors1
        3 -> preset.colors3
        else -> preset.colors2
    }

    fun updateBound(drawHeight: Float, totalHeight: Float, totalWidth: Float) {
        if (cachedBoundDrawHeight == drawHeight &&
            cachedBoundTotalHeight == totalHeight &&
            cachedBoundTotalWidth == totalWidth
        ) {
            return
        }
        val heightRatio = drawHeight / totalHeight
        if (totalWidth <= totalHeight) {
            bound[0] = 0f
            bound[1] = 1f - heightRatio
            bound[2] = 1f
            bound[3] = heightRatio
        } else {
            val aspectRatio = totalWidth / totalHeight
            val contentCenterY = 1f - heightRatio / 2f
            bound[0] = 0f
            bound[1] = contentCenterY - aspectRatio / 2f
            bound[2] = 1f
            bound[3] = aspectRatio
        }
        runtimeShader.setFloatUniform("uBound", bound)
        cachedBoundDrawHeight = drawHeight
        cachedBoundTotalHeight = totalHeight
        cachedBoundTotalWidth = totalWidth
    }

    fun updatePresetIfNeeded(preset: DynamicBgPreset) {
        if (appliedPreset === preset) return
        runtimeShader.setFloatUniform("uPoints", preset.points)
        runtimeShader.setFloatUniform("uLightOffset", preset.lightOffset)
        runtimeShader.setFloatUniform("uSaturateOffset", preset.saturateOffset)
        appliedPreset = preset
    }
}

private fun Modifier.dynamicBgDraw(
    painter: DynamicBgPainter,
    preset: DynamicBgPreset,
    surface: Color,
    playing: Boolean,
    colorStage: () -> Float,
): Modifier = this then DynamicBgElement(painter, preset, surface, playing, colorStage)

private data class DynamicBgElement(
    val painter: DynamicBgPainter,
    val preset: DynamicBgPreset,
    val surface: Color,
    val playing: Boolean,
    val colorStage: () -> Float,
) : ModifierNodeElement<DynamicBgNode>() {

    override fun create(): DynamicBgNode = DynamicBgNode(painter, preset, surface, playing, colorStage)

    override fun update(node: DynamicBgNode) {
        node.update(painter, preset, surface, playing, colorStage)
    }
}

private class DynamicBgNode(
    private var painter: DynamicBgPainter,
    private var preset: DynamicBgPreset,
    private var surface: Color,
    private var playing: Boolean,
    private var colorStage: () -> Float,
) : Modifier.Node(), DrawModifierNode {

    private var animationJob: Job? = null
    private var animTime = 0f
    private var startOffset = 0f

    override fun onAttach() {
        if (playing) startAnimation()
    }

    override fun onDetach() {
        animationJob?.cancel()
        animationJob = null
    }

    fun update(
        painter: DynamicBgPainter,
        preset: DynamicBgPreset,
        surface: Color,
        playing: Boolean,
        colorStage: () -> Float,
    ) {
        this.painter = painter
        this.preset = preset
        this.surface = surface
        this.colorStage = colorStage
        if (this.playing != playing) {
            this.playing = playing
            if (playing) startAnimation() else {
                animationJob?.cancel()
                animationJob = null
            }
        }
        invalidateDraw()
    }

    private fun startAnimation() {
        animationJob?.cancel()
        startOffset = animTime
        animationJob = coroutineScope.launch {
            val minDeltaNanos = 1_000_000_000L / 60L
            val origin = withFrameNanos { it }
            var lastEmit = origin
            while (isActive) {
                val now = withFrameNanos { it }
                if (now - lastEmit < minDeltaNanos) continue
                lastEmit = now
                animTime = startOffset + (now - origin) / 1_000_000_000f
                invalidateDraw()
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawRect(surface)
        painter.updateResolution(size.width, size.height)
        painter.updateBound(size.height * 0.8f, size.height, size.width)
        painter.updatePresetIfNeeded(preset)
        painter.updateColors(preset, colorStage())
        painter.updateAnimTime(animTime)
        painter.updatePointsAnim(animTime, preset)
        drawRect(painter.brush)
        drawContent()
    }
}