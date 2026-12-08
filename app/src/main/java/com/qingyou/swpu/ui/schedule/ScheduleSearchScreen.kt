package com.qingyou.swpu.ui.schedule

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qingyou.swpu.QingYouApplication
import com.qingyou.swpu.data.color.courseColorsForIndex
import com.qingyou.swpu.data.color.kCoursePalette
import com.qingyou.swpu.data.model.Course
import com.qingyou.swpu.data.model.ExamRecord
import com.qingyou.swpu.data.model.GradeRecord
import com.qingyou.swpu.ui.exams.ExamPageCache
import com.qingyou.swpu.data.model.Semester
import com.qingyou.swpu.ui.LocalPageHost
import com.qingyou.swpu.ui.PageHost
import com.qingyou.swpu.ui.glass.GlassDialog
import com.qingyou.swpu.ui.glass.Haptics
import com.qingyou.swpu.ui.glass.KyantMiuixBackdrop
import com.qingyou.swpu.ui.glass.LocalAppBackdrop
import com.qingyou.swpu.ui.theme.appCardBase
import com.qingyou.swpu.ui.theme.appPageBase
import com.qingyou.swpu.ui.wallpaper.Wallpaper
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop as MiuixBlurBackdrop
import com.qingyou.swpu.ui.glass.PageGlassCard
import top.yukonga.miuix.kmp.glass.GlassSearchOverlay
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalDate
import kotlin.math.abs

private val kWeekdayLabels = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
private val GradeGreen = Color(0xFF34B87A)

private enum class SearchCategory(val label: String) {
    ALL("全部"),
    COURSE("课程"),
    TEACHER("教师"),
}

/** 同一门课（同教学班）的多节安排合并为一条搜索结果，附带同学期成绩（若有）。 */
private data class CourseHit(
    val semester: Semester,
    val name: String,
    val teacher: String,
    val className: String,
    val meetings: List<Course>,
    val grade: GradeRecord?,
)

/** 一条考试安排，附带同学期同科目的成绩（若有）。 */
private data class ExamHit(
    val semester: Semester,
    val exam: ExamRecord,
    val grade: GradeRecord?,
)

private class SearchIndex(
    val courses: List<CourseHit>,
    val exams: List<ExamHit>,
)

/**
 * 课表搜索页：跨全部已收录学期，检索课程、教师、教室以及考试科目/考场。
 * 数据默认来自本地课表/考试/成绩缓存；页面底部「完整收录」可联网补齐全部学期
 * （受 5 次/秒限速）。命中考试或课程时，若该学期已有成绩则一并展示分数、绩点与学分。
 *
 * 页面本体是 Miuix [GlassSearchOverlay]：由 [expanded] 驱动，打开时搜索胶囊从顶栏
 * 区域落下、背景与内容淡入（Nexio 同款「从顶栏长出」），关闭时反向收起；结果滚动时
 * 组件自带胶囊玻璃化与顶栏渐进模糊。本页只负责数据、筛选与收录流程。
 * 由 MainTabs 常驻组合（关闭时组件自行返回空），因此再次打开能复用展开动画。
 */
@Composable
fun ScheduleSearchScreen(
    expanded: Boolean,
    onBack: () -> Unit,
    /** 搜索页是否显示壁纸（与当前页面的壁纸策略一致） */
    showWallpaper: Boolean = false,
) {
    var category by remember { mutableStateOf(SearchCategory.ALL) }
    val ctx = LocalContext.current
    val app = QingYouApplication.deps(ctx)
    val keyboard = LocalSoftwareKeyboardController.current
    var index by remember { mutableStateOf<SearchIndex?>(null) }
    val scope = rememberCoroutineScope()
    var collecting by remember { mutableStateOf(false) }
    var collectStatus by remember { mutableStateOf<String?>(null) }
    var showCollectConfirm by remember { mutableStateOf(false) }
    // 常驻组合：只在第一次展开时建索引，避免冷启动就多做一遍 IO
    LaunchedEffect(expanded) {
        if (!expanded || index != null) return@LaunchedEffect
        // 当前学期可能刚刷新、尚未与磁盘完全一致：优先用页面内存里的那份
        val currentSemester = SchedulePageCache.selectedState.value
        val currentCourses = SchedulePageCache.coursesState.value
        index = withContext(Dispatchers.IO) {
            buildSearchIndex(app, currentSemester, currentCourses)
        }
    }

    fun startCompleteCollect() {
        if (collecting) return
        collecting = true
        collectStatus = "正在重新获取学期列表…"
        scope.launch {
            try {
                val summary = collectAllData(app) { collectStatus = it }
                // 新收录的学期已落盘：立即刷新课表/考试页的学期列表，无需重启
                refreshSemesterListsFromDisk(app)
                // 收录完成后按磁盘重建索引（当前学期也走新落盘的数据）
                val currentSemester = SchedulePageCache.selectedState.value
                val currentCourses = SchedulePageCache.coursesState.value
                index = withContext(Dispatchers.IO) {
                    buildSearchIndex(app, currentSemester, currentCourses)
                }
                collectStatus = buildString {
                    if (summary.courses == 0 && summary.exams == 0 && summary.grades == 0) {
                        append("收录完成，但未获取到可用数据")
                    } else {
                        append(
                            "收录完成：${summary.semesters} 个学期，" +
                                "${summary.courses} 门课程 / ${summary.exams} 场考试 / " +
                                "${summary.grades} 条成绩",
                        )
                    }
                    if (summary.failures > 0) append("；${summary.failures} 项未获取")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                collectStatus = "完整收录失败：${e.message ?: "网络错误"}"
            } finally {
                collecting = false
            }
        }
    }

    // 搜索浮层不是 Page 槽：用独立 PageHost 兜住 GlassDialog 的 dialogActive 写入，
    // 避免与真实页面注册的底栏状态互相覆盖。
    val dialogHost = remember { PageHost() }
    // 搜索页画在 AppScreen 捕获层【之外】，对话框若继续采样 LocalAppBackdrop，
    // 折射出来的是被盖住的课表页。给搜索页内容单独录一层，只在浮层内替换采样源。
    val searchBackdrop = rememberLayerBackdrop()
    // 分类条钉在搜索胶囊下方，画在捕获层之外采样滚动中的结果列表（层内自采样会递归）
    val categoryBackdrop = remember(searchBackdrop) { KyantMiuixBackdrop(searchBackdrop) }
    Box(Modifier.fillMaxSize()) {
        val listState = rememberLazyListState()
        // 与考试页一致：有全局壁纸时分类条常驻通透玻璃（页面本身就是图，静止态也给模糊与投影）；
        // 无壁纸时按滚动状态显隐（还在顶部只留白轨，结果滚过才淡入玻璃）
        val categoryMaterialShown by remember {
            derivedStateOf {
                Wallpaper.shownGlobally ||
                    listState.firstVisibleItemIndex > 0 ||
                    listState.firstVisibleItemScrollOffset > 0
            }
        }
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        GlassSearchOverlay(
            expanded = expanded,
            onDismissRequest = onBack,
            // 与分类条同一门槛：结果没滚动时输入框/关闭键保持实底，滚过之后一起转玻璃
            scrollMaterialThreshold = 0.dp,
            label = "搜索课程、教室、考试或教师",
            scrollOffset = {
                if (listState.firstVisibleItemIndex > 0) {
                    Float.MAX_VALUE
                } else {
                    listState.firstVisibleItemScrollOffset.toFloat()
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) { query ->
            // 搜索页内容的独立捕获层：既是分类条/对话框的采样源，也保证
            // 结果滚到分类条下方时玻璃有真实内容可折射。底色必须是捕获层
            // 子节点（与 AppScreen 同一约束），否则卡片间隙是透明像素，
            // 玻璃会发黑。
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().layerBackdrop(searchBackdrop)) {
                    // 搜索页位于 AppScreen 捕获层之外：自己铺与页面同构的背景。
                    // 支持壁纸：启用壁纸且当前页面策略允许时画壁纸 + 压暗遮罩，
                    // 否则回落页面基色（Miuix 浮层自带的 surface 背景被这层盖住）。
                    val wp = if (showWallpaper && Wallpaper.shown) {
                        Wallpaper.displayBitmap.value ?: Wallpaper.bitmap.value
                    } else {
                        null
                    }
                    val ime = WindowInsets.ime
                    Box(
                        Modifier
                            .matchParentSize()
                            .layout { measurable, constraints ->
                                // 键盘弹出时 Miuix 内容层被 imePadding 压缩；背景层补回
                                // IME 高度，保持与无键盘时同尺寸、同裁切 —— 壁纸不随
                                // 键盘上下移动（多出的部分绘制到键盘下方，不可见）。
                                val imePx = ime.getBottom(this)
                                val expandedH = constraints.maxHeight + imePx
                                val placeable = measurable.measure(
                                    Constraints.fixed(constraints.maxWidth, expandedH),
                                )
                                layout(constraints.maxWidth, constraints.maxHeight) {
                                    placeable.place(0, 0)
                                }
                            },
                    ) {
                        Box(Modifier.fillMaxSize().background(appPageBase()))
                        if (wp != null) {
                            Image(
                                bitmap = wp,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Box(
                                Modifier.fillMaxSize().background(
                                    Color.Black.copy(alpha = Wallpaper.dim.value),
                                ),
                            )
                        }
                    }
                    SearchResultList(
                        listState = listState,
                        // 搜索胶囊底缘 statusTop+48dp → 20dp 间隙 → 分类条 40dp
                        // → 16dp 间隙，列表从这里开始，滚动时从分类条下方穿过
                        topPadding = statusTop + 124.dp,
                        index = index,
                        query = query.trim(),
                        category = category,
                        collecting = collecting,
                        collectStatus = collectStatus,
                        titleColor = if (wp != null) {
                            Wallpaper.adaptiveInk(MiuixTheme.colorScheme.onBackgroundVariant)
                        } else {
                            MiuixTheme.colorScheme.onBackgroundVariant
                        },
                        onCollect = {
                            if (!collecting) {
                                // 键盘展开时确认框会被输入法顶住，先收起再弹
                                keyboard?.hide()
                                showCollectConfirm = true
                            }
                        },
                    )
                }
                }
        }
        // 分类条画在搜索浮层之上：浮层自带的顶栏渐进模糊带会对内容做均匀色洗，
        // 分类条若留在带内，会被盖出一条横向硬边（玻璃再折射这个边就露出分界线）。
        // 独立出来后玻璃直接采样本页结果捕获层，折射边缘干净；开合随浮层淡入淡出。
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(260, delayMillis = 80)),
            exit = fadeOut(tween(120)),
            modifier = Modifier.align(Alignment.TopStart).fillMaxWidth(),
        ) {
            CategoryTabs(
                selected = category,
                onSelect = { category = it },
                materialShown = categoryMaterialShown,
                backdrop = categoryBackdrop,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = statusTop + 68.dp),
            )
        }
        // 宿主没有 NavigationEvent 分发器时 Miuix 的返回处理不生效，补一个普通返回；
        // 对话框显示期间让位给 GlassDialog 自己的返回处理
        BackHandler(enabled = expanded && !showCollectConfirm) { onBack() }
        CompositionLocalProvider(
            LocalPageHost provides dialogHost,
            // 浮层内玻璃对话框改采搜索页内容，而不是被盖住的课表页
            LocalAppBackdrop provides searchBackdrop,
        ) {
            // 完整收录先二次确认：会重新访问教务并逐学期请求，必须让用户明确触发
            GlassDialog(
                visible = showCollectConfirm,
                onDismissRequest = { showCollectConfirm = false },
                title = "完整收录？",
                textString = "将重新获取学期列表，并逐学期收录全部学期的课程、考试与成绩。" +
                    "请求限制为每秒 5 次，学期较多时需要等待一段时间；" +
                    "已收录的数据不会被空结果覆盖。",
                confirmText = "开始收录",
                onConfirm = {
                    showCollectConfirm = false
                    startCompleteCollect()
                },
                dismissText = "取消",
                onDismiss = { showCollectConfirm = false },
            )
        }
    }
}

/** 搜索结果列表：分类 Tab + 课程/考试分组卡 + 完整收录入口。 */
@Composable
private fun SearchResultList(
    listState: LazyListState,
    topPadding: Dp,
    index: SearchIndex?,
    query: String,
    category: SearchCategory,
    collecting: Boolean,
    collectStatus: String?,
    titleColor: Color,
    onCollect: () -> Unit,
) {
    val courseHits = remember(index, query, category) {
        index?.courses?.filter { it.matches(query, category) }.orEmpty()
    }
    val examHits = remember(index, query, category) {
        index?.exams?.filter { it.matches(query, category) }.orEmpty()
    }
    val total = courseHits.size + examHits.size
    // 换关键词回到列表顶：不沿用上一个关键词的滚动位置
    LaunchedEffect(query) { listState.scrollToItem(0) }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = topPadding,
            bottom = 32.dp,
        ),
    ) {
        if (index == null) {
            item {
                SearchMessageCard(
                    message = "正在读取已收录的课表、考试与成绩…",
                    loading = true,
                )
            }
        } else if (total == 0) {
            item {
                SearchMessageCard(
                    message = when {
                        query.isNotEmpty() -> "没有找到与「$query」相关的${if (category == SearchCategory.ALL) "内容" else category.label}。"
                        category == SearchCategory.ALL -> "还没有已收录的课表、考试或成绩数据。"
                        else -> "「${category.label}」分类下暂无已收录数据。"
                    },
                    loading = false,
                )
            }
        } else {
            val colorIndex = SchedulePageCache.courseColorIndexState.value
            if (courseHits.isNotEmpty()) {
                item {
                    SmallTitle(
                        text = "课程 · ${courseHits.size} 门",
                        textColor = titleColor,
                        insideMargin = PaddingValues(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 8.dp),
                    )
                    PageGlassCard {
                        courseHits.forEach { hit ->
                            CourseHitRow(hit, colorIndex)
                        }
                    }
                }
            }
            if (examHits.isNotEmpty()) {
                item {
                    SmallTitle(
                        text = "考试 · ${examHits.size} 条",
                        textColor = titleColor,
                        insideMargin = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = if (courseHits.isEmpty()) 14.dp else 22.dp,
                            bottom = 8.dp,
                        ),
                    )
                    PageGlassCard {
                        examHits.forEach { hit ->
                            ExamHitRow(hit)
                        }
                    }
                }
            }
        }
        item {
            Spacer(Modifier.height(24.dp))
            CollectionFooter(
                collecting = collecting,
                status = collectStatus,
                onCollect = onCollect,
            )
        }
    }
}

/** 分类筛选：Miuix 滑动指示器分段条（与考试页同款），换类时轻触反馈。 */
@Composable
private fun CategoryTabs(
    selected: SearchCategory,
    onSelect: (SearchCategory) -> Unit,
    materialShown: Boolean,
    backdrop: MiuixBlurBackdrop,
    modifier: Modifier = Modifier,
) {
    GlassSegmentedTabRow(
        tabs = SearchCategory.entries.map { it.label },
        selectedIndex = selected.ordinal,
        onSelect = {
            if (it != selected.ordinal) Haptics.tap()
            onSelect(SearchCategory.entries[it])
        },
        backdrop = backdrop,
        surfaceAlpha = if (materialShown) 1f else 0f,
        modifier = modifier.fillMaxWidth().cancelVerticalSwipeSelection(),
    )
}

/**
 * 分类条横跨列表顶部，从它上面起手的纵向滑动会被组件在抬起时当成一次点选。
 * 在 Initial 阶段吃掉「纵向起手」手势的抬起事件，避免滚动误切换分类；
 * 点按与横向拖动选择不受影响。
 */
private fun Modifier.cancelVerticalSwipeSelection(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var vertical = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            val dx = change.position.x - down.position.x
            val dy = change.position.y - down.position.y
            if (!vertical && abs(dy) > viewConfiguration.touchSlop && abs(dy) > abs(dx)) {
                vertical = true
            }
            if (!change.pressed) {
                if (vertical) change.consume()
                break
            }
        }
    }
}

/** 读取中 / 无结果提示卡：与结果卡同底，保持页面层级一致。 */
@Composable
private fun SearchMessageCard(
    message: String,
    loading: Boolean,
) {
    val scheme = MiuixTheme.colorScheme
    PageGlassCard {
        if (loading) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(size = 18.dp, strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text(
                    message,
                    modifier = Modifier.weight(1f),
                    style = MiuixTheme.textStyles.body2,
                    lineHeight = 20.sp,
                    color = scheme.onSurfaceVariantSummary,
                )
            }
        } else {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    Icons.Outlined.SearchOff,
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                    tint = scheme.onSurfaceVariantActions,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    message,
                    style = MiuixTheme.textStyles.body2,
                    lineHeight = 20.sp,
                    textAlign = TextAlign.Center,
                    color = scheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

/**
 * 页面底部收录入口：数据默认只来自本地缓存，点卡片联网补齐全部学期。
 * 收录中卡片不可点，图标位换成进度圈并在副标题显示当前进度/结果。
 */
@Composable
private fun CollectionFooter(
    collecting: Boolean,
    status: String?,
    onCollect: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    PageGlassCard(
        onClick = if (collecting) null else onCollect,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(scheme.primary.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center,
            ) {
                if (collecting) {
                    CircularProgressIndicator(size = 18.dp, strokeWidth = 2.dp)
                } else {
                    Icon(
                        Icons.Outlined.CloudDownload,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = scheme.primary,
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (collecting) "正在完整收录…" else "完整收录",
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Medium,
                    color = scheme.onSurfaceContainer,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    status ?: "获取全部学期的课程、考试与成绩",
                    style = MiuixTheme.textStyles.footnote1,
                    lineHeight = 18.sp,
                    color = if (collecting) scheme.primary else scheme.onSurfaceVariantSummary,
                )
            }
            if (!collecting) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = scheme.onSurfaceVariantActions,
                )
            }
        }
    }
}

/** 课程结果行：课程色条 + 课名 + 学期 + 教师/教室 + 每条上课安排 + 已有成绩。 */
@Composable
private fun CourseHitRow(hit: CourseHit, colorIndex: Map<String, Int>?) {
    val scheme = MiuixTheme.colorScheme
    val index = colorIndex?.get(hit.name)
        ?: (abs(hit.name.hashCode()) % kCoursePalette.size)
    val accent = courseColorsForIndex(index, isSystemInDarkTheme()).second
    val locations = hit.meetings.map { it.location }.filter { it.isNotEmpty() }.distinct()
    val rooms = locations.ifEmpty {
        hit.meetings.map { it.campus }.filter { it.isNotEmpty() }.distinct()
    }
    val meta = listOf(hit.teacher, rooms.joinToString("、"))
        .filter { it.isNotEmpty() }
        .joinToString(" · ")
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        // 与考试页一致：色条按 IntrinsicSize 精确覆盖「标题 + 第二行」，其余行落在色条外
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(
                Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(accent),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        hit.name,
                        modifier = Modifier.weight(1f),
                        style = MiuixTheme.textStyles.headline2,
                        fontWeight = FontWeight.Medium,
                        color = scheme.onSurfaceContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        hit.semester.label,
                        style = MiuixTheme.textStyles.footnote2,
                        color = scheme.onSurfaceVariantActions,
                        maxLines = 1,
                    )
                }
                if (meta.isNotEmpty()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        meta,
                        style = MiuixTheme.textStyles.body2,
                        color = scheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            hit.meetings.joinToString("\n") { meetingText(it) },
            style = MiuixTheme.textStyles.footnote1,
            lineHeight = 19.sp,
            color = scheme.onSurfaceVariantSummary.copy(alpha = 0.8f),
            modifier = Modifier.padding(start = 16.dp),
        )
        hit.grade?.let {
            Spacer(Modifier.height(4.dp))
            GradeLine(it, includeTeacher = false, modifier = Modifier.padding(start = 16.dp))
        }
    }
}

/** 考试结果行：考试科目 + 学期 + 考试名称/时间 + 考场/座位 + 已有成绩。 */
@Composable
private fun ExamHitRow(hit: ExamHit) {
    val scheme = MiuixTheme.colorScheme
    val exam = hit.exam
    val time = listOf(exam.ksmc, exam.kssj).filter { it.isNotEmpty() }.joinToString(" · ")
    val room = listOf(exam.xqmc, exam.jxlmc, exam.cdmc)
        .filter { it.isNotEmpty() }
        .joinToString(" ")
    val seat = exam.zwh.takeIf { it.isNotEmpty() && it != "0" }
    val place = listOf(room, seat?.let { "座位 $it" })
        .filterNotNull()
        .filter { it.isNotEmpty() }
        .joinToString(" · ")
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(
                Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(scheme.primary),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        subjectName(exam.kcmc),
                        modifier = Modifier.weight(1f),
                        style = MiuixTheme.textStyles.headline2,
                        fontWeight = FontWeight.Medium,
                        color = scheme.onSurfaceContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        hit.semester.label,
                        style = MiuixTheme.textStyles.footnote2,
                        color = scheme.onSurfaceVariantActions,
                        maxLines = 1,
                    )
                }
                if (time.isNotEmpty()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        time,
                        style = MiuixTheme.textStyles.footnote1,
                        lineHeight = 19.sp,
                        color = scheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
        if (place.isNotEmpty()) {
            Spacer(Modifier.height(3.dp))
            Text(
                place,
                style = MiuixTheme.textStyles.footnote1,
                lineHeight = 19.sp,
                color = scheme.onSurfaceVariantSummary.copy(alpha = 0.8f),
                modifier = Modifier.padding(start = 16.dp),
            )
        }
        hit.grade?.let {
            Spacer(Modifier.height(4.dp))
            GradeLine(it, includeTeacher = true, modifier = Modifier.padding(start = 16.dp))
        }
    }
}

/** 已有成绩：分数 / 绩点 / 学分，考试与课程结果共用；绿色强调。 */
@Composable
private fun GradeLine(grade: GradeRecord, includeTeacher: Boolean, modifier: Modifier = Modifier) {
    val parts = buildList {
        add("成绩 ${grade.cj}")
        val gpa = grade.computedGpaText
        if (gpa.isNotEmpty()) add("绩点 $gpa")
        if (grade.xf > 0) add("${creditText(grade.xf)} 学分")
        if (includeTeacher && grade.jsxm.isNotBlank() && grade.jsxm != "无") add("教师 ${grade.jsxm}")
    }
    Text(
        parts.joinToString(" · "),
        style = MiuixTheme.textStyles.footnote1,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Medium,
        color = GradeGreen,
        modifier = modifier,
    )
}

private fun creditText(v: Double): String =
    if (v % 1.0 == 0.0) v.toInt().toString() else v.toString()

/** 考试科目名带课程号前缀（如 "12274A0161/物流法律法规"），成绩表只存纯课名。 */
private fun subjectName(raw: String): String =
    raw.substringAfterLast('/').trim().ifEmpty { raw.trim() }

private fun meetingText(c: Course): String {
    val day = kWeekdayLabels.getOrElse(c.dayOfWeek - 1) { "周${c.dayOfWeek}" }
    val sections = c.rawTime.ifBlank {
        if (c.sections.isEmpty()) "" else "${c.sections.first()}-${c.sections.last()}节"
    }
    return listOf(day, sections, c.weeksText)
        .filter { it.isNotEmpty() }
        .joinToString(" · ")
}

private fun CourseHit.matches(q: String, category: SearchCategory): Boolean {
    // 分类只保留 全部/课程/教师：教室与考试不再单独成 Tab，仍可在「全部」中搜索
    if (q.isEmpty()) return true
    return when (category) {
        SearchCategory.ALL -> name.contains(q, true) ||
            teacher.contains(q, true) ||
            className.contains(q, true) ||
            meetings.any { it.location.contains(q, true) || it.campus.contains(q, true) }
        SearchCategory.COURSE -> name.contains(q, true) || className.contains(q, true)
        SearchCategory.TEACHER -> teacher.contains(q, true)
    }
}

private fun ExamHit.matches(q: String, category: SearchCategory): Boolean {
    // 考试只在「全部」分类出现（含考场/学院/校区检索）
    if (category != SearchCategory.ALL) return false
    if (q.isEmpty()) return true
    return exam.kcmc.contains(q, true) ||
        exam.ksmc.contains(q, true) ||
        exam.cdmc.contains(q, true) ||
        exam.jxlmc.contains(q, true) ||
        exam.xqmc.contains(q, true)
}

private fun GradeRecord.hasScore(): Boolean {
    val v = cj.trim()
    return v.isNotEmpty() && v != "无"
}

/**
 * 读取全部已收录学期：课表、考试、成绩各自独立缓存，只展示实际存在的本地数据。
 * 优先用磁盘数据（完整收录刚写入的那份），磁盘缺失时才回落到页面内存。
 */
private suspend fun buildSearchIndex(
    app: QingYouApplication,
    currentSemester: Semester?,
    currentCourses: List<Course>,
): SearchIndex {
    val semesters = (app.cache.loadCachedSemesters() + listOfNotNull(currentSemester?.takeIf { it.isStandard }))
        .distinct()
        .sortedByDescending { it.rank }
    val courses = mutableListOf<CourseHit>()
    val exams = mutableListOf<ExamHit>()
    for (sem in semesters) {
        val diskCourses = app.cache.load(sem)?.result?.courses.orEmpty()
        val schedule = when {
            diskCourses.isNotEmpty() -> diskCourses
            sem == currentSemester -> currentCourses
            else -> emptyList()
        }
        val gradeList = app.cache.loadGrades(sem)?.items.orEmpty()
            .filter { it.hasScore() }
        // 考试科目名可能带 "课程号/" 前缀，统一按纯课名分组；同名课程优先匹配教师
        val grades = gradeList.groupBy { subjectName(it.kcmc) }
        fun gradeOf(name: String, teacher: String? = null): GradeRecord? {
            val list = grades[subjectName(name)] ?: return null
            return if (teacher.isNullOrBlank()) {
                list.firstOrNull()
            } else {
                list.firstOrNull { it.jsxm == teacher } ?: list.firstOrNull()
            }
        }
        schedule.groupBy { Triple(it.name, it.teacher, it.className) }
            .forEach { (key, meetings) ->
                courses += CourseHit(
                    semester = sem,
                    name = key.first,
                    teacher = key.second,
                    className = key.third,
                    meetings = meetings
                        .distinctBy { "${it.dayOfWeek}|${it.rawTime}|${it.weeksText}|${it.location}" }
                        .sortedWith(compareBy({ it.dayOfWeek }, { it.sections.firstOrNull() ?: 0 })),
                    grade = gradeOf(key.first, key.second),
                )
            }
        app.cache.loadExams(sem)?.items.orEmpty().forEach { exam ->
            exams += ExamHit(sem, exam, gradeOf(exam.kcmc))
        }
    }
    return SearchIndex(
        courses = courses.sortedWith(
            compareByDescending<CourseHit> { it.semester.rank }.thenBy { it.name },
        ),
        exams = exams.sortedWith(
            compareByDescending<ExamHit> { it.semester.rank }.thenBy { it.exam.kssj },
        ),
    )
}

/** 请求起点最小间隔 200ms（≈每秒最多 5 次），完整收录期间共用同一个节拍器。 */
private class RequestPacer(private val minIntervalMs: Long = 200L) {
    private var lastAt = 0L

    suspend fun await() {
        if (lastAt > 0) {
            val wait = lastAt + minIntervalMs - SystemClock.elapsedRealtime()
            if (wait > 0) delay(wait)
        }
        lastAt = SystemClock.elapsedRealtime()
    }
}

private data class CollectSummary(
    val semesters: Int,
    val courses: Int,
    val exams: Int,
    val grades: Int,
    val failures: Int,
)

/** 完整收录写盘后立即刷新课表/考试页的学期列表，免得用户重启才看到新收录的学期。 */
private suspend fun refreshSemesterListsFromDisk(app: QingYouApplication) {
    val cached = app.cache.loadCachedSemestersWithData()
        .ifEmpty { app.cache.loadCachedSemesters() }
    if (cached.isEmpty()) return
    val merged = (cached + listOfNotNull(SchedulePageCache.selectedState.value))
        .distinct()
    val sorted = app.client.sortSemesters(merged)
    SchedulePageCache.semestersState.value = sorted
    ExamPageCache.semestersState.value = sorted
}

/**
 * 完整收录：重新读取教务的学年列表，对每个候选学期拉取课程、考试、成绩并写入本地缓存。
 * 所有网络请求共用 [RequestPacer]，起点间隔 ≥200ms（每秒不超过 5 次）；
 * 课程为空的学期不再请求考试/成绩。单个学期/单项失败只计数、不中断其余学期；
 * 空结果不落盘，避免污染已有缓存与列表。
 */
private suspend fun collectAllData(
    app: QingYouApplication,
    onProgress: (String) -> Unit,
): CollectSummary {
    val pacer = RequestPacer()
    pacer.await()
    val candidates = app.client.fetchSemesters().filter { it.isStandard }
    if (candidates.isEmpty()) throw IllegalStateException("未获取到学期列表")

    var semesters = 0
    var courses = 0
    var exams = 0
    var grades = 0
    var failures = 0
    candidates.forEachIndexed { index, sem ->
        onProgress("正在收录 ${sem.label}（${index + 1}/${candidates.size}）…")
        var saved = false
        // 课程为空（有效的“无课学期”）即停止该学期的考试/成绩请求：
        // 这类学期没有可收录的数据，继续请求只会制造无意义的失败计数
        var scheduleKnownEmpty = false
        try {
            pacer.await()
            val result = app.client.fetchSchedule(sem)
            if (result.courses.isNotEmpty()) {
                app.cache.save(sem, result)
                courses += result.courses.size
                saved = true
            } else {
                scheduleKnownEmpty = true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failures++
        }
        if (!scheduleKnownEmpty) {
            try {
                pacer.await()
                val items = app.client.fetchExams(sem)
                if (items.isNotEmpty()) {
                    app.cache.saveExams(sem, items)
                    exams += items.size
                    saved = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failures++
            }
            try {
                pacer.await()
                val items = app.client.fetchGrades(sem)
                if (items.isNotEmpty()) {
                    app.cache.saveGrades(sem, items)
                    grades += items.size
                    saved = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failures++
            }
        }
        if (saved) semesters++
    }
    return CollectSummary(semesters, courses, exams, grades, failures)
}
