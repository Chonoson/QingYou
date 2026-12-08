package com.qingyou.swpu.ui.theme

import androidx.compose.ui.graphics.Color

// 主题种子色：航海蓝（与 Flutter 版 AppTheme.seedColor = #0061A4 保持一致）
val Seed = Color(0xFF0061A4)

// 浅色：全面中性灰阶（对齐 Nexio/HyperOS，不再使用冷蓝灰）。
// 卡片近纯白，页面底为中性灰；若高亮屏上分组轮廓过淡，可加深 LightPageBase。
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceContainer = Color(0xFFF4F4F4)
val LightPageBase = Color(0xFFF4F4F4)
val LightOnSurface = Color(0xFF1B1B1B)
val LightOnSurfaceVariant = Color(0xFF4B4B4B)
val LightOutlineVariant = Color(0xFFD9D9D9)
val LightOutline = Color(0xFF767676) // 次级灰（时间轴/节次辅助文字）

// 深色：中性黑灰（页面纯黑、卡片一档浮起，对齐 Nexio）
val DarkSurface = Color(0xFF000000)
val DarkSurfaceContainer = Color(0xFF242424)
val DarkOnSurface = Color(0xFFE2E2E2)
val DarkOnSurfaceVariant = Color(0xFFC6C6C6)
val DarkOutlineVariant = Color(0xFF424242)
val DarkOutline = Color(0xFF919191)
