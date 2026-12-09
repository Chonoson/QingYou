package com.qingyou.swpu.ui.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qingyou.swpu.QingYouApplication
import com.qingyou.swpu.data.model.FreeClassroom
import com.qingyou.swpu.data.model.FreeClassroomQuery
import com.qingyou.swpu.data.net.EduException
import com.qingyou.swpu.ui.ScreenScaffold
import com.qingyou.swpu.ui.glass.GlassTopBar
import com.qingyou.swpu.ui.settings.GroupDivider
import com.qingyou.swpu.ui.settings.SettingsCard
import com.qingyou.swpu.ui.settings.SettingsSectionTitle
import com.qingyou.swpu.ui.theme.appPageBase
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

// 第一组为抓包实际验证过的条件（6-9 节），默认选中，确保开箱即用；其余为常用大节组合。
private val SECTIONS = listOf(6 to 9, 1 to 2, 3 to 4, 5 to 6, 7 to 8, 9 to 10, 11 to 12)
private val SECTION_LABELS = SECTIONS.mapIndexed { i, s ->
    "${s.first}-${s.second}节" + if (i == 0) "（已验证）" else ""
}
// 抓包确认 XXXQDM=01 为南充校区；成都校区 02 为常见编码，若查不到请单独抓包确认。
private val CAMPUS_OPTIONS = listOf("南充校区" to "01", "成都校区" to "02")
private val DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd")

/**
 * 空闲教室原生查询页：日期 / 节次 / 校区 → 教务接口 → 教室列表。
 *
 * 接口契约已按 2026-12-09 抓包确认并集中在 ClassroomEndpoint；
 * 查询为单次只读操作，不落盘。顶栏「网页查询」作为后备入口。
 */
@Composable
fun FreeClassroomScreen(
    onBack: () -> Unit,
    onOpenWeb: () -> Unit,
) {
    val ctx = LocalContext.current
    val app = QingYouApplication.deps(ctx)
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme

    var date by remember { mutableStateOf(LocalDate.now()) }
    var sectionIndex by remember { mutableIntStateOf(0) }   // 默认 6-9 节（抓包验证组）
    var campusIndex by remember { mutableIntStateOf(0) }    // 默认南充校区（抓包确认）

    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<FreeClassroom>>(emptyList()) }
    var queried by remember { mutableStateOf(false) }

    fun runQuery() {
        error = null
        queried = true
        loading = true
        scope.launch {
            runCatching {
                app.client.fetchFreeClassrooms(
                    FreeClassroomQuery(
                        date = date.format(DATE_FORMAT),
                        sectionStart = SECTIONS[sectionIndex].first,
                        sectionEnd = SECTIONS[sectionIndex].second,
                        campusCode = CAMPUS_OPTIONS[campusIndex].second,
                    ),
                )
            }.onSuccess { fetched ->
                results = fetched
                loading = false
            }.onFailure { e ->
                results = emptyList()
                error = if (e is EduException) {
                    e.message ?: "教务接口返回异常"
                } else {
                    e.message ?: "查询失败，请检查网络或会话状态"
                }
                loading = false
            }
        }
    }

    ScreenScaffold(hideBottomBar = true) {
        Column(Modifier.fillMaxSize().background(appPageBase())) {
            GlassTopBar(
                title = "空闲教室查询",
                backgroundColor = appPageBase(),
                leading = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
                    }
                },
                trailing = {
                    IconButton(onClick = onOpenWeb) {
                        Icon(Icons.Filled.OpenInBrowser, "网页查询")
                    }
                },
            )

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
            ) {
                Spacer(Modifier.height(8.dp))
                SettingsSectionTitle("查询条件")
                SettingsCard {
                    ToolFieldLabel("日期")
                    Spacer(Modifier.height(4.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { date = date.minusDays(1) }) {
                            Icon(Icons.Filled.Remove, "前一天")
                        }
                        Text(
                            date.format(DATE_FORMAT),
                            modifier = Modifier.weight(1f),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            color = scheme.onSurface,
                        )
                        IconButton(onClick = { date = date.plusDays(1) }) {
                            Icon(Icons.Filled.Add, "后一天")
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    ToolFieldLabel("节次范围")
                    Spacer(Modifier.height(6.dp))
                    ToolSegmentedChoice(SECTION_LABELS, sectionIndex, { sectionIndex = it })

                    Spacer(Modifier.height(14.dp))
                    ToolFieldLabel("校区")
                    Spacer(Modifier.height(6.dp))
                    ToolSegmentedChoice(
                        CAMPUS_OPTIONS.map { it.first },
                        campusIndex,
                        { campusIndex = it },
                    )

                    Spacer(Modifier.height(10.dp))
                    Text(
                        "按教务系统当前口径：第二教学楼 · 多媒体教室；如需其它条件请点右上角网页查询。",
                        fontSize = 11.sp,
                        color = scheme.outline,
                    )
                }

                Spacer(Modifier.height(12.dp))
                ToolPrimaryButton(
                    label = "查询空闲教室",
                    onClick = { runQuery() },
                    icon = Icons.Filled.Search,
                    loading = loading,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "只读查询，请遵守学校教务系统使用规范，不要频繁请求。",
                    fontSize = 11.sp,
                    color = scheme.outline,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )

                if (error != null) {
                    Spacer(Modifier.height(12.dp))
                    SettingsCard {
                        Text(
                            error!!,
                            fontSize = 13.sp,
                            color = scheme.error,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    }
                }

                if (queried && !loading && error == null) {
                    Spacer(Modifier.height(8.dp))
                    SettingsSectionTitle("查询结果（${results.size}）")
                    if (results.isEmpty()) {
                        SettingsCard {
                            Text(
                                "该条件下暂无数据。可尝试切换日期，或点右上角用网页查询。",
                                fontSize = 13.sp,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                            )
                        }
                    } else {
                        SettingsCard {
                            results.forEachIndexed { idx, item ->
                                if (idx > 0) GroupDivider()
                                Column(
                                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                ) {
                                    Text(
                                        item.room,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = scheme.onSurface,
                                    )
                                    val detail = listOfNotNull(
                                        item.building.takeIf { it.isNotEmpty() },
                                        item.campus.takeIf { it.isNotEmpty() },
                                        item.capacity?.let { "容量 $it" },
                                        item.note.takeIf { it.isNotEmpty() },
                                    ).joinToString(" · ")
                                    if (detail.isNotEmpty()) {
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            detail,
                                            fontSize = 12.sp,
                                            color = scheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(100.dp))
            }
        }
    }
}
