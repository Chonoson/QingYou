package com.qingyou.swpu.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.qingyou.swpu.QingYouApplication
import com.qingyou.swpu.data.export.CsvExportResult
import com.qingyou.swpu.data.export.WakeupCsvExporter
import com.qingyou.swpu.data.model.Semester
import com.qingyou.swpu.ui.glass.GlassDialog
import com.qingyou.swpu.ui.glass.GlassPopupSelectableItem
import com.qingyou.swpu.ui.glass.LocalMiuixBackdrop
import com.qingyou.swpu.ui.schedule.SchedulePageCache
import com.qingyou.swpu.ui.sync.DailySync
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.glass.GlassSecondaryPopup
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全局「更多」菜单状态：手机挂顶栏「⋮」，平板挂侧栏右上角；内容与锚点先后无关，
 * 打开时记录入口（图标、是否含「设置」）。
 */
class OverflowMenuState {
    var open: Boolean by mutableStateOf(false)
        private set
    var anchor: GlassPopupAnchor? by mutableStateOf(null)
        private set
    /** 侧栏已提供「设置」入口时为 false，菜单里不再重复 */
    var includeSettings: Boolean = true
        private set

    /**
     * 跳页重挂计数：+1 时两个弹层以 show=false 重新组合（跳过收合动画、瞬间消失），
     * 用完一次就停在静止态，下次打开仍能播放完整的展开动画。
     */
    var resetToken: Int by mutableIntStateOf(0)
        private set

    /** 导出结果对话框（成功后提示分享/复制） */
    var exportResult: CsvExportResult? by mutableStateOf(null)
    /** 手动刷新确认对话框 */
    var refreshConfirm: Boolean by mutableStateOf(false)

    fun open(anchor: GlassPopupAnchor, includeSettings: Boolean) {
        this.anchor = anchor
        this.includeSettings = includeSettings
        open = true
    }

    /** 普通收起（点外部/返回）：保留 Miuix 的收合动画。 */
    fun close() {
        open = false
    }

    /**
     * 从菜单跳页：直接重挂弹层为静止态，跳过收合动画。
     * 收合底与锚点替身画在外壳浮层（页面之上），若与页面进场重叠会压在新页上方；
     * 旧版本菜单在页内子树里，会被进场页天然盖住，所以不受影响。
     */
    fun closeForNavigation() {
        open = false
        resetToken++
    }
}

/**
 * 全局「更多」菜单：Miuix 玻璃弹层，从入口按钮表面展开。
 * - 顶栏「⋮」与侧栏右上角「更多」共用（锚点不同，内容一致）；
 * - 两个入口的弹层都常驻组合（show=false 起步）：首次打开也能播放完整的
 *   "从按钮表面长出" 动画（GlassTransformPopup 若以 show=true 首次组合，
 *   updateTransition 直接取终态、动画会丢失）；
 * - 从菜单跳页（设置/工具箱）时弹层按 resetToken 重挂回静止态：瞬间消失、
 *   不进收合动画，避免浮层残影与页面进场重叠压在新页上方；下次打开仍能完整展开；
 * - 「学期选择」行展开 [GlassSecondaryPopup] 二级；
 * - 菜单在任意页面可用：数据一律取 [SchedulePageCache]（进程级），换学期/刷新
 *   通过版本令牌通知课表页（页面不在场时由下次进入补做）。
 */
@Composable
fun AppOverflowMenu(
    state: OverflowMenuState,
    topAnchor: GlassPopupAnchor,
    railAnchor: GlassPopupAnchor,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTools: () -> Unit,
    onOpenCalendar: () -> Unit = {},
    onOpenNews: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val app = QingYouApplication.deps(ctx)
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val backdrop = LocalMiuixBackdrop.current
    val semesters = SchedulePageCache.semestersState.value
    val selectedSemester = SchedulePageCache.selectedState.value

    var secondary by remember { mutableStateOf(false) }
    var stacked by remember { mutableStateOf(false) }
    // 触发行静止范围（窗口坐标）：打开二级前冻结，二级弹层按它展开
    var rowBounds by remember { mutableStateOf(Rect.Zero) }
    var frozenBounds by remember { mutableStateOf(Rect.Zero) }
    var primaryWidth by remember { mutableStateOf(GlassPopupDefaults.MinWidth) }
    // 一级收起时清掉二级，避免下次打开残留
    LaunchedEffect(state.open) { if (!state.open) secondary = false }
    // 宿主没有导航分发器时 Miuix 的预测性返回不生效，补一个普通返回
    if (LocalNavigationEventDispatcherOwner.current == null) {
        BackHandler(enabled = state.open) {
            if (secondary) secondary = false else onDismiss()
        }
    }

    val rows: @Composable ColumnScope.() -> Unit = {
        if (state.includeSettings) {
            GlassPopupItem(
                text = "设置",
                summaryColor = MiuixTheme.colorScheme.onSurfaceContainer,
                onClick = {
                    state.closeForNavigation()
                    onOpenSettings()
                },
            )
        }
        GlassPopupItem(
            text = "导出课表 CSV",
            summaryColor = MiuixTheme.colorScheme.onSurfaceContainer,
            onClick = {
                val courses = SchedulePageCache.coursesState.value
                onDismiss()
                if (courses.isEmpty()) {
                    Toast.makeText(ctx, "当前暂无课表可导出", Toast.LENGTH_SHORT).show()
                } else {
                    scope.launch {
                        val out = WakeupCsvExporter.export(ctx, courses)
                        if (out == null) {
                            Toast.makeText(ctx, "课表导出失败", Toast.LENGTH_SHORT).show()
                        } else {
                            state.exportResult = out
                        }
                    }
                }
            },
        )
        GlassPopupItem(
            text = "学期选择",
            showArrow = true,
            summaryColor = MiuixTheme.colorScheme.onSurfaceContainer,
            // 二级打开时箭头转向；预测性返回回收时跟随进度转回
            arrowRotation = {
                if (stacked) 90f * (1f - (state.anchor?.secondaryBackProgress ?: 0f)) else 0f
            },
            modifier = Modifier.onGloballyPositioned {
                if (!stacked) rowBounds = it.boundsInWindow()
            },
            onClick = {
                frozenBounds = rowBounds
                stacked = true
                secondary = true
            },
        )
        GlassPopupItem(
            text = "月视图日历",
            summaryColor = MiuixTheme.colorScheme.onSurfaceContainer,
            onClick = {
                state.closeForNavigation()
                onOpenCalendar()
            },
        )
        GlassPopupItem(
            text = "教务处通知",
            summaryColor = MiuixTheme.colorScheme.onSurfaceContainer,
            onClick = {
                state.closeForNavigation()
                onOpenNews()
            },
        )
        GlassPopupItem(
            text = "工具箱",
            summaryColor = MiuixTheme.colorScheme.onSurfaceContainer,
            onClick = {
                state.closeForNavigation()
                onOpenTools()
            },
        )
        GlassPopupItem(
            text = "手动刷新",
            summaryColor = MiuixTheme.colorScheme.onSurfaceContainer,
            onClick = {
                onDismiss()
                state.refreshConfirm = true
            },
        )
    }

    Box(Modifier.fillMaxSize()) {
        // 菜单跳页时按 resetToken 重挂为静止态：弹层瞬间消失，
        // 不与页面进场动画重叠（收合残影会压在新页上方）
        key(state.resetToken) {
            // 顶栏入口：图标与顶栏按钮本体一致
            GlassTransformPopup(
                show = state.open && state.anchor === topAnchor,
                onDismissRequest = onDismiss,
                anchor = topAnchor,
                backdrop = backdrop,
                anchorContent = {
                    Icon(
                        Icons.Filled.MoreVert,
                        null,
                        Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                },
                stacked = stacked,
                sizing = GlassPopupSizing(minWidth = 200.dp, maxWidth = 240.dp),
                onMeasured = { primaryWidth = with(density) { it.width.toDp() } },
                content = rows,
            )
            // 侧栏右上角入口：图标与 rail 按钮本体一致
            GlassTransformPopup(
                show = state.open && state.anchor === railAnchor,
                onDismissRequest = onDismiss,
                anchor = railAnchor,
                backdrop = backdrop,
                anchorContent = {
                    Icon(
                        Icons.Filled.MoreVert,
                        null,
                        Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                },
                stacked = stacked,
                sizing = GlassPopupSizing(minWidth = 200.dp, maxWidth = 240.dp),
                onMeasured = { primaryWidth = with(density) { it.width.toDp() } },
                content = rows,
            )
        }
        // 学期二级弹层：挂在实际使用的锚点上（随一级弹层一起收合）
        val anchor = state.anchor
        if (anchor != null) {
            GlassSecondaryPopup(
                show = secondary,
                onDismissRequest = { secondary = false },
                anchorBounds = frozenBounds,
                backdrop = backdrop,
                materialAnchor = anchor,
                sizing = GlassPopupSizing(minWidth = primaryWidth, maxWidth = 240.dp),
                onDismissFinished = { stacked = false },
            ) {
                GlassPopupItem(
                    text = "学期选择",
                    showArrow = true,
                    arrowRotation = { -90f },
                    summaryColor = MiuixTheme.colorScheme.onSurfaceContainer,
                    onClick = { secondary = false },
                )
                semesters.forEach { sem ->
                    GlassPopupSelectableItem(
                        text = sem.label,
                        selected = sem == selectedSemester,
                        onClick = {
                            secondary = false
                            onDismiss()
                            selectSemester(sem)
                        },
                    )
                }
            }
        }
    }

    // 导出结果（挂在外壳浮层：主窗口坐标）
    state.exportResult?.let { res ->
        GlassDialog(
            visible = true,
            onDismissRequest = { state.exportResult = null },
            title = "课表已导出",
            text = {
                androidx.compose.foundation.layout.Column {
                    Text(
                        "已保存为 WakeUp 课程表兼容 CSV，可通过文件管理器或分享发送到 WakeUp 导入：",
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(0.68f),
                    )
                    androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                    Text(
                        res.displayPath,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmText = "分享",
            onConfirm = {
                state.exportResult = null
                val uri = res.shareUri
                if (uri != null) {
                    runCatching {
                        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/csv"
                            putExtra(android.content.Intent.EXTRA_STREAM, uri)
                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        ctx.startActivity(android.content.Intent.createChooser(intent, "分享课表 CSV"))
                    }.onFailure {
                        Toast.makeText(ctx, "无法调起分享", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            dismissText = "复制路径",
            onDismiss = {
                state.exportResult = null
                runCatching {
                    val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                        as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("路径", res.displayPath))
                    Toast.makeText(ctx, "文件路径已复制", Toast.LENGTH_SHORT).show()
                }
            },
        )
    }

    // 导出结果（挂在外壳浮层：主窗口坐标）
    state.exportResult?.let { res ->
        GlassDialog(
            visible = true,
            onDismissRequest = { state.exportResult = null },
            title = "课表已导出",
            text = {
                androidx.compose.foundation.layout.Column {
                    Text(
                        "已保存为 WakeUp 课程表兼容 CSV，可通过文件管理器或分享发送到 WakeUp 导入：",
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(0.68f),
                    )
                    androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                    Text(
                        res.displayPath,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmText = "分享",
            onConfirm = {
                state.exportResult = null
                val uri = res.shareUri
                if (uri != null) {
                    runCatching {
                        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/csv"
                            putExtra(android.content.Intent.EXTRA_STREAM, uri)
                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        ctx.startActivity(android.content.Intent.createChooser(intent, "分享课表 CSV"))
                    }.onFailure {
                        Toast.makeText(ctx, "无法调起分享", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            dismissText = "复制路径",
            onDismiss = {
                state.exportResult = null
                runCatching {
                    val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                        as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("路径", res.displayPath))
                    Toast.makeText(ctx, "文件路径已复制", Toast.LENGTH_SHORT).show()
                }
            },
        )
    }

    // 手动刷新确认：课表页在场时立即强制重载；不在场则记录令牌，下次进入补做
    GlassDialog(
        visible = state.refreshConfirm,
        onDismissRequest = { state.refreshConfirm = false },
        title = "确认刷新？",
        textString = "刷新会重新访问教务系统获取最新数据。请勿频繁刷新，以免被服务器判定为异常行为。",
        confirmText = "确认刷新",
        onConfirm = {
            state.refreshConfirm = false
            DailySync.start(app)
            SchedulePageCache.refreshVersionState.value++
        },
        dismissText = "取消",
        onDismiss = { state.refreshConfirm = false },
    )
}

/** 任意页面换学期：置为未加载（离开课表页时由进入路径重新读盘）+ 版本令牌让在场页面立即重载。 */
private fun selectSemester(sem: Semester) {
    if (sem == SchedulePageCache.selectedState.value) return
    SchedulePageCache.selectedState.value = sem
    SchedulePageCache.loadedState.value = false
    SchedulePageCache.semesterVersionState.value++
}