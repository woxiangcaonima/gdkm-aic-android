package net.gdkm.aic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import net.gdkm.aic.data.AicClient
import net.gdkm.aic.data.Course
import net.gdkm.aic.data.LocalStore
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

private val Green = Color(0xFF0FAE87)
private val BgGray = Color(0xFFF2F4F7)
private val Ink = Color(0xFF16232E)
private val Muted = Color(0xFF8494A3)
private val HairLine = Color(0xFFF0F3F6)
private val White = Color(0xFFFFFFFF)

/** 只在完全没拿到服务端校历时兜底用，正常走 anchor */
private val FALLBACK_TERM_START: LocalDate = LocalDate.of(2026, 8, 31)
private const val TOTAL_WEEKS = 20

private fun weekOne(anchor: LocalDate?): LocalDate = anchor ?: FALLBACK_TERM_START

private fun dateOf(anchor: LocalDate?, week: Int, dayIndex: Int): LocalDate =
    weekOne(anchor).plusDays((((week - 1) * 7) + dayIndex).toLong())

private fun weekOf(date: LocalDate, anchor: LocalDate?): Int =
    (ChronoUnit.DAYS.between(weekOne(anchor), date).toInt() / 7) + 1

private val DAY_NAMES = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
private val BLOCKS = listOf(
    "1-2节" to "08:30",
    "3-4节" to "10:20",
    "5-6节" to "14:00",
    "7-8节" to "15:30",
    "9-10节" to "18:30",
    "11-12节" to "20:00"
)

private data class Palette(val bg: Color, val fg: Color)

private val PALETTE = listOf(
    Palette(Color(0xFFE6F6EF), Color(0xFF0C7D59)),
    Palette(Color(0xFFE8F0FE), Color(0xFF1A57A3)),
    Palette(Color(0xFFFDECEF), Color(0xFFA32B4A)),
    Palette(Color(0xFFFFF3E0), Color(0xFF8A5B00)),
    Palette(Color(0xFFEFE9FE), Color(0xFF5533A8)),
    Palette(Color(0xFFE4F5FA), Color(0xFF0A6E85))
)

private fun colorOf(name: String): Palette {
    var h = 0
    for (ch in name) h = (h * 31 + ch.code) % 997
    return PALETTE[h % PALETTE.size]
}

private fun dateText(anchor: LocalDate?, week: Int, dayIndex: Int): String {
    val d = dateOf(anchor, week, dayIndex)
    return "%02d-%02d".format(d.monthValue, d.dayOfMonth)
}

private fun dayIndexOf(day: String): Int {
    val i = DAY_NAMES.indexOf(day)
    return if (i < 0) 0 else i
}

@Composable
fun App() {
    val context = LocalContext.current
    val client = remember { AicClient(LocalStore(context.applicationContext)) }
    var loggedIn by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    if (loggedIn) {
        ScheduleTab(client = client, onLogout = { client.clearSession(); loggedIn = false })
    } else {
        LoginArea(busy = busy, error = error) { user, pwd ->
            busy = true
            error = null
            scope.launch {
                val result = client.login(user, pwd)
                busy = false
                if (result.isSuccess) {
                    loggedIn = true
                } else {
                    error = result.exceptionOrNull()?.message ?: "登录失败"
                }
            }
        }
    }
}

/* ==================== 登录 ==================== */

@Composable
private fun LoginArea(busy: Boolean, error: String?, onLogin: (String, String) -> Unit) {
    var user by remember { mutableStateOf("") }
    var pwd by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().background(BgGray).verticalScroll(rememberScrollState())
    ) {
        Column(
            Modifier.fillMaxWidth().background(Green).statusBarsPadding()
                .padding(horizontal = 24.dp).padding(top = 28.dp, bottom = 32.dp)
        ) {
            Text("AIC 助手", color = White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text("广东科贸 · 课表直连", color = White.copy(alpha = 0.85f), fontSize = 12.sp)
        }

        Column(Modifier.padding(20.dp)) {
            OutlinedTextField(
                value = user,
                onValueChange = { user = it },
                label = { Text("学号") },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = pwd,
                onValueChange = { pwd = it },
                label = { Text("密码") },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth()
            )

            if (!error.isNullOrEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(error, color = Color(0xFFD1483C), fontSize = 11.sp)
            }

            Spacer(Modifier.height(18.dp))
            Button(
                onClick = { onLogin(user.trim(), pwd) },
                enabled = !busy && user.isNotBlank() && pwd.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Green),
                modifier = Modifier.fillMaxWidth().height(46.dp)
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = White,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text("登录", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                "密码只用来向学校服务器换取会话，本地不保存、不发给第三方。",
                color = Muted,
                fontSize = 9.sp,
                lineHeight = 14.sp
            )
        }
    }
}

/* ==================== 首页 ==================== */

private fun weekdayLabel(d: LocalDate): String = "周" + "一二三四五六日"[d.dayOfWeek.value - 1]

private fun startMinutes(t: String): Int {
    val p = t.split(":")
    return (p.getOrNull(0)?.toIntOrNull() ?: 0) * 60 + (p.getOrNull(1)?.toIntOrNull() ?: 0)
}

private fun countdownText(now: Int, start: Int): String {
    val diff = start - now
    if (diff <= 0) return "正在上课"
    val h = diff / 60
    val m = diff % 60
    return if (h > 0) "${h} 小时 ${m} 分" else "${m} 分钟"
}

@Composable
private fun HomeTab(
    courses: List<Course>,
    loading: Boolean,
    error: String?,
    offline: Boolean,
    onGoSchedule: () -> Unit
) {
    val today = LocalDate.now()
    val todayIdx = today.dayOfWeek.value - 1
    val todayCourses = courses.filter { dayIndexOf(it.day) == todayIdx }
    val nowMinutes = LocalTime.now().let { it.hour * 60 + it.minute }
    val next = todayCourses.firstOrNull { startMinutes(it.startTime) > nowMinutes }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {

        // 下一节课
        Column(
            Modifier.padding(horizontal = 14.dp).padding(top = 12.dp)
                .fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(White)
                .padding(18.dp)
        ) {
            Text("下一节课", fontSize = 10.sp, color = Muted)
            Spacer(Modifier.height(7.dp))
            when {
                loading && courses.isEmpty() -> Text("加载中…", fontSize = 13.sp, color = Muted)
                !error.isNullOrEmpty() && courses.isEmpty() ->
                    Text(error, fontSize = 11.sp, color = Color(0xFFD1483C))
                next != null -> {
                    Text(
                        next.name,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = Ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${next.startTime} - ${next.endTime}",
                            fontSize = 13.sp,
                            color = Green,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            next.room.replace("教学楼", ""),
                            fontSize = 12.sp,
                            color = Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        countdownText(nowMinutes, startMinutes(next.startTime)) + " · " + next.teacher,
                        fontSize = 10.sp,
                        color = Muted
                    )
                }
                todayCourses.isEmpty() ->
                    Text("今天没课，可以歇一天", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ink)
                else ->
                    Text("今天的课都上完了", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ink)
            }
        }

        // 今日课程
        Text(
            "今日 ${todayCourses.size} 节",
            fontSize = 10.sp,
            color = Muted,
            modifier = Modifier.padding(start = 18.dp, top = 16.dp, bottom = 6.dp)
        )

        if (todayCourses.isEmpty()) {
            Box(
                Modifier.padding(horizontal = 14.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp)).background(White).padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("今天没有课", fontSize = 11.sp, color = Muted)
            }
        } else {
            for (c in todayCourses) {
                val done = startMinutes(c.endTime) < nowMinutes
                Row(
                    Modifier.padding(horizontal = 14.dp).padding(bottom = 8.dp)
                        .fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(White)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.width(52.dp)) {
                        Text(
                            c.startTime,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (done) Muted else Ink
                        )
                        Text(c.endTime, fontSize = 9.sp, color = Muted)
                    }
                    Box(
                        Modifier.width(3.dp).height(30.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (done) HairLine else colorOf(c.name).fg)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            c.name,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (done) Muted else Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            c.room.replace("教学楼", ""),
                            fontSize = 10.sp,
                            color = Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (done) Text("已上", fontSize = 9.sp, color = Muted)
                }
            }
        }

        // 快捷入口
        Row(Modifier.padding(horizontal = 14.dp).padding(top = 8.dp, bottom = 16.dp)) {
            QuickCard("整周课表", "看七天排课", Modifier.weight(1f), true, onGoSchedule)
            Spacer(Modifier.width(10.dp))
            QuickCard("宿舍电量", "接口未接", Modifier.weight(1f), false) { }
        }
    }
}

@Composable
private fun QuickCard(
    title: String,
    sub: String,
    modifier: Modifier,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(White)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(14.dp)
    ) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (enabled) Ink else Muted)
        Text(sub, fontSize = 10.sp, color = Muted)
    }
}

/* ==================== 课表 Tab ==================== */

@Composable
private fun ScheduleTab(client: AicClient, onLogout: () -> Unit) {
    var tab by remember { mutableStateOf(0) }
    var anchor by remember { mutableStateOf(client.weekOneMonday()) }
    var week by remember {
        mutableStateOf(
            weekOf(LocalDate.now(), client.weekOneMonday()).coerceIn(1, TOTAL_WEEKS)
        )
    }
    var courses by remember { mutableStateOf<List<Course>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var offline by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Course?>(null) }

    LaunchedEffect(week, tab) {
        if (tab <= 1) {
            val cached = client.cachedWeek(week)
            courses = cached.orEmpty()
            offline = false
            error = null
            loading = true
            runCatching { client.fetchWeek(week) }
                .onSuccess {
                    courses = it.courses
                    it.weekOneMonday?.let { d -> anchor = d }
                }
                .onFailure {
                    offline = cached != null
                    if (cached == null) error = it.message ?: "加载失败"
                }
            loading = false
        }
    }

    Column(Modifier.fillMaxSize().background(BgGray)) {
        Column(
            Modifier.fillMaxWidth().background(Green).statusBarsPadding()
                .padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 12.dp)
        ) {
            Text(
                if (tab == 0) "今天" else "我的课表",
                color = White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            val today = LocalDate.now()
            Text(
                if (tab == 0) {
                    "第 $week 周 · " + "%02d-%02d".format(today.monthValue, today.dayOfMonth) +
                        " " + weekdayLabel(today)
                } else {
                    "2026-2027 学年 第一学期 · 实时"
                },
                color = White.copy(alpha = 0.85f),
                fontSize = 11.sp
            )
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (tab) {
                0 -> HomeTab(
                    courses = courses,
                    loading = loading,
                    error = error,
                    offline = offline,
                    onGoSchedule = { tab = 1 }
                )
                1 -> ScheduleBody(
                    week = week,
                    anchor = anchor,
                    onWeek = { week = it },
                    courses = courses,
                    loading = loading,
                    error = error,
                    offline = offline,
                    onSelect = { selected = it }
                )
                else -> Placeholder(tab, onLogout)
            }
        }

        TabBar(current = tab, onSelect = { tab = it })
    }

    selected?.let { c ->
        AlertDialog(
            onDismissRequest = { selected = null },
            confirmButton = {
                TextButton(onClick = { selected = null }) { Text("关闭") }
            },
            title = { Text(c.name, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    DetailRow("时间", "${c.startTime} - ${c.endTime}")
                    DetailRow("星期", "${c.day} ${c.date}")
                    DetailRow("教师", c.teacher.ifEmpty { "未标注" })
                    DetailRow("地点", c.room.ifEmpty { "未标注" })
                    DetailRow("周次", c.weekText.ifEmpty { "未标注" })
                    DetailRow("节次", c.periodText.ifEmpty { "—" })
                }
            }
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, color = Muted, fontSize = 11.sp, modifier = Modifier.width(40.dp))
        Text(value, color = Ink, fontSize = 12.sp)
    }
}

@Composable
private fun ScheduleBody(
    week: Int,
    anchor: LocalDate?,
    onWeek: (Int) -> Unit,
    courses: List<Course>,
    loading: Boolean,
    error: String?,
    offline: Boolean,
    onSelect: (Course) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        // 周切换
        Row(
            Modifier.padding(horizontal = 12.dp).padding(top = 10.dp, bottom = 8.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp)).background(White)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = { if (week > 1) onWeek(week - 1) }) {
                Text("‹", fontSize = 18.sp, color = Green)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("第 $week 周", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text(
                    "${dateText(anchor, week, 0)} ~ ${dateText(anchor, week, 6)}",
                    fontSize = 10.sp,
                    color = Muted
                )
            }
            TextButton(onClick = { if (week < TOTAL_WEEKS) onWeek(week + 1) }) {
                Text("›", fontSize = 18.sp, color = Green)
            }
        }

        Text(
            text = if (offline) {
                "离线缓存 · 没连上学校服务器"
            } else {
                "校历锚点：第 1 周 " + "%02d-%02d".format(
                    weekOne(anchor).monthValue,
                    weekOne(anchor).dayOfMonth
                ) + "（来自教务表头）"
            },
            fontSize = 9.sp,
            color = if (offline) Color(0xFFE07A3C) else Muted,
            modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp)
        )

        Box(
            Modifier.weight(1f).padding(horizontal = 12.dp)
                .clip(RoundedCornerShape(14.dp)).background(White)
        ) {
            Column(Modifier.fillMaxSize()) {
                // 表头
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Spacer(Modifier.width(44.dp))
                    for (d in 0..6) {
                        Column(
                            Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                DAY_NAMES[d],
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Ink
                            )
                            Text(dateText(anchor, week, d), fontSize = 8.sp, color = Muted)
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(HairLine))

                // 6 个大节
                for (b in 0..5) {
                    Row(Modifier.fillMaxWidth().height(62.dp)) {
                        Column(
                            Modifier.width(44.dp).fillMaxHeight(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                BLOCKS[b].first,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Ink
                            )
                            Text(BLOCKS[b].second, fontSize = 7.sp, color = Muted)
                        }
                        for (d in 0..6) {
                            Box(
                                Modifier.weight(1f).fillMaxHeight()
                                    .border(0.5.dp, HairLine)
                            ) {
                                val cell = courses.filter {
                                    it.blockIndex == b && dayIndexOf(it.day) == d
                                }
                                if (cell.isNotEmpty()) {
                                    Box(Modifier.fillMaxSize()) {
                                        CourseCard(cell.first()) { onSelect(cell.first()) }
                                        // 同一格有两门以上（不同周次交替）时标个角标，不再静默吞掉
                                        if (cell.size > 1) {
                                            Text(
                                                "${cell.size}门",
                                                modifier = Modifier.align(Alignment.TopEnd).padding(2.dp)
                                                    .clip(RoundedCornerShape(3.dp))
                                                    .background(Ink).padding(horizontal = 2.dp, vertical = 1.dp),
                                                fontSize = 6.sp,
                                                color = White
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (loading) {
                Box(
                    Modifier.fillMaxSize().background(White.copy(alpha = 0.7f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = Green, strokeWidth = 2.dp)
                }
            }

            if (!loading && !error.isNullOrEmpty()) {
                Box(
                    Modifier.fillMaxSize().background(White.copy(alpha = 0.94f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error, color = Color(0xFFD1483C), fontSize = 11.sp)
                        Spacer(Modifier.height(10.dp))
                        Text("下拉无效，点箭头重试或重新登录", color = Muted, fontSize = 9.sp)
                    }
                }
            }

            if (!loading && error.isNullOrEmpty() && courses.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("第 $week 周暂无课程安排", color = Muted, fontSize = 11.sp)
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun CourseCard(course: Course, onClick: () -> Unit) {
    val p = colorOf(course.name)
    Column(
        Modifier.fillMaxSize().padding(2.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(p.bg)
            .clickable(onClick = onClick)
            .padding(3.dp)
    ) {
        Text(
            course.name,
            fontSize = 8.sp,
            lineHeight = 10.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            fontWeight = FontWeight.Bold,
            color = p.fg
        )
        Text(
            course.room.replace("教学楼", ""),
            fontSize = 6.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = p.fg.copy(alpha = 0.8f)
        )
    }
}

/* ==================== 其他 Tab ==================== */

@Composable
private fun Placeholder(tab: Int, onLogout: () -> Unit) {
    val title = when (tab) {
        2 -> "成绩查询"
        else -> "我的"
    }
    val desc = when (tab) {
        2 -> "接口已摸清：xscj.aspx 按学期提交，这一版先不接"
        else -> "账号会话只保留在本机内存，退出即清空"
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(Modifier.padding(18.dp)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink)
            Spacer(Modifier.height(4.dp))
            Text(desc, fontSize = 11.sp, color = Muted, lineHeight = 16.sp)
        }
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                .clip(RoundedCornerShape(14.dp)).background(White)
                .padding(vertical = 40.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("这一版先把课表跑通\n其余模块用同样的方式接", fontSize = 11.sp, color = Muted)
        }
        if (tab == 3) {
            Spacer(Modifier.height(16.dp))
            TextButton(
                onClick = onLogout,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
            ) {
                Text("退出登录", color = Color(0xFFD1483C), fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun TabBar(current: Int, onSelect: (Int) -> Unit) {
    val labels = listOf("首页", "课表", "成绩", "我的")
    Row(
        Modifier.fillMaxWidth().background(White).navigationBarsPadding().height(56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        labels.forEachIndexed { i, label ->
            Column(
                Modifier.weight(1f).fillMaxHeight().clickable { onSelect(i) },
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier.width(18.dp).height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (i == current) Green else Color.Transparent)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    label,
                    fontSize = 11.sp,
                    color = if (i == current) Green else Muted,
                    fontWeight = if (i == current) FontWeight.Bold else FontWeight.Normal
                )
            }
        }
    }
}
