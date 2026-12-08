package com.qingyou.swpu.ui

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import com.qingyou.swpu.QingYouApplication

/**
 * 平板端 UI（Beta）开关（默认关闭）。
 *
 * 开启后宽屏设备（≥600dp）才使用平板布局：玻璃侧栏、设置分屏、原地切页；
 * 关闭时全端保持手机式布局（底栏 + 覆盖式页面 + 预测性返回滑动）。
 * 与 [com.qingyou.swpu.ui.wallpaper.Wallpaper] 同构：启动读一次偏好进状态、
 * 设置页写穿，界面即时重组，无需重启。
 */
object TabletUi {

    val enabled = mutableStateOf(false)

    fun attach(ctx: Context) {
        enabled.value = QingYouApplication.deps(ctx).store.loadTabletUi()
    }

    fun setEnabled(ctx: Context, value: Boolean) {
        QingYouApplication.deps(ctx).store.saveTabletUi(value)
        enabled.value = value
    }
}