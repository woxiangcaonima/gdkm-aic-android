package net.gdkm.aic.data

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.IdentityHashMap

/**
 * 单节课。
 *
 * @param day          星期，如"周四"
 * @param date         日期，如"12-03"（来自表头）
 * @param startTime    开始时间，如"08:30"
 * @param endTime      结束时间，如"10:00"
 * @param sectionStart 起始小节，如 1
 * @param sectionEnd   结束小节，如 4
 * @param name         课程名
 * @param teacher      任课教师
 * @param periodText   原始节次文本，如"01~04节"
 * @param weekText     原始周次文本，如"[4,10,14,16周] 星期四"
 * @param room         上课地点
 * @param blockLabel   所在大节标签
 */
data class Course(
    val day: String,
    val date: String,
    val startTime: String,
    val endTime: String,
    val sectionStart: Int,
    val sectionEnd: Int,
    val name: String,
    val teacher: String,
    val periodText: String,
    val weekText: String,
    val room: String,
    val blockLabel: String
) {
    /** 落在第几个大节（0 起） */
    val blockIndex: Int get() = if (sectionStart <= 0) 0 else (sectionStart - 1) / 2
}

/**
 * 一周课表的表头信息。
 *
 * 强智的课表表头本身就写着真实日期（"周一 11-30"），
 * 所以「第 1 周是哪天」这件事不用猜、也不用让用户填开学日期，
 * 直接从服务端返回的任意一周反推即可：
 *
 *     第 1 周周一 = 该周周一 − (周次 − 1) × 7 天
 */
data class WeekMeta(
    /** 这一周的周一日期，解析失败为 null */
    val mondayDate: LocalDate?,
    /** 表头七天的日期，解析失败为空 */
    val dates: List<LocalDate>
) {
    /**
     * 由这一周反推第 1 周周一。
     * @param week 这次请求的周次（1 起）
     */
    fun weekOneMonday(week: Int): LocalDate? =
        mondayDate?.minusWeeks((week - 1).coerceAtLeast(0).toLong())
}

object ScheduleParser {

    private val TIME_RE = Regex("""(\d{1,2}:\d{2})~(\d{1,2}:\d{2})""")
    // 服务端写的是半角括号 "(01、02小节)"，以前只认全角，结果节次全解析成 0
    private val SEC_RE = Regex("""[（(]\s*(\d{1,2})\s*[、,，\-~至]\s*(\d{1,2})\s*小节\s*[）)]""")
    // 兜底：标签里的"第一大节"
    private val BLOCK_RE = Regex("""第([一二三四五六七八九十]+)大节""")
    private val PERIOD_RE = Regex("""\d+~\d+节""")
    private val DATE_RE = Regex("""\d{1,2}-\d{1,2}""")

    private val CN_NUM = mapOf(
        '一' to 1, '二' to 2, '三' to 3, '四' to 4, '五' to 5,
        '六' to 6, '七' to 7, '八' to 8, '九' to 9, '十' to 10
    )

    private fun cnToInt(s: String): Int? {
        if (s.isEmpty()) return null
        if (s == "十") return 10
        if (s.contains("十")) {
            val parts = s.split("十")
            val tens = parts.getOrNull(0)?.firstOrNull()?.let { CN_NUM[it] } ?: 0
            val ones = parts.getOrNull(1)?.firstOrNull()?.let { CN_NUM[it] } ?: 0
            return if (tens == 0) 10 + ones else tens * 10 + ones
        }
        return CN_NUM[s.first()]
    }

    /** 解析表头日期，用于确定教学周锚点 */
    fun parseMeta(html: String): WeekMeta {
        if (html.isEmpty()) return WeekMeta(null, emptyList())
        val table = Jsoup.parse(html).getElementById("timetable")
            ?: return WeekMeta(null, emptyList())

        val headers = table.select("thead th").map { it.text().trim() }
        if (headers.size < 2) return WeekMeta(null, emptyList())

        val dates = headers.drop(1).mapNotNull { toLocalDate(DATE_RE.find(it)?.value) }
        val monday = dates.firstOrNull()
        return WeekMeta(monday, dates)
    }

    fun parseAll(html: String): Pair<WeekMeta, List<Course>> =
        parseMeta(html) to parse(html)

    /**
     * 把 "11-30" 变成 LocalDate。
     * 表头不带年份，取离今天最近的那一年（跨年时自动落到上一年或下一年）。
     */
    fun toLocalDate(md: String?, today: LocalDate = LocalDate.now()): LocalDate? {
        if (md == null) return null
        val parts = md.split("-")
        val month = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val day = parts.getOrNull(1)?.toIntOrNull() ?: return null

        fun of(year: Int) = runCatching { LocalDate.of(year, month, day) }.getOrNull()

        var date = of(today.year) ?: return null
        if (ChronoUnit.DAYS.between(today, date) > 182) {
            date = of(today.year - 1) ?: date
        } else if (ChronoUnit.DAYS.between(today, date) < -182) {
            date = of(today.year + 1) ?: date
        }
        return date
    }

    fun parse(html: String): List<Course> {
        if (html.isEmpty()) return emptyList()
        val doc = Jsoup.parse(html)
        val table = doc.getElementById("timetable") ?: return emptyList()

        val headers = table.select("thead th").map { it.text().trim() }
        if (headers.size < 2) return emptyList()
        val dayHeaders = headers.drop(1)

        val labels = ArrayList<String>()
        val bodyRows = ArrayList<List<Element>>()

        for (tr in table.select("tr")) {
            val tds = tr.select("td")
            if (tds.isEmpty()) continue
            val label = tds.first().text().trim()
            if (label.startsWith("备注")) continue
            labels.add(label)
            bodyRows.add(tds.drop(1))
        }

        val grid = HashMap<Pair<Int, Int>, Element>()
        bodyRows.forEachIndexed { row, cells ->
            var col = 1
            for (td in cells) {
                while (grid.containsKey(row to col)) col++
                val rowSpan = td.attr("rowspan").toIntOrNull() ?: 1
                val colSpan = td.attr("colspan").toIntOrNull() ?: 1
                for (dr in 0 until rowSpan) {
                    for (dc in 0 until colSpan) {
                        grid[row + dr to col + dc] = td
                    }
                }
                col += colSpan
            }
        }

        val firstPos = IdentityHashMap<Element, Pair<Int, Int>>()
        for ((pos, td) in grid) {
            val cur = firstPos[td]
            if (cur == null || pos.first < cur.first || (pos.first == cur.first && pos.second < cur.second)) {
                firstPos[td] = pos
            }
        }

        val result = ArrayList<Course>()
        for ((td, pos) in firstPos) {
            val row = pos.first
            val col = pos.second
            val dayHeader = dayHeaders.getOrNull(col - 1) ?: continue
            val parts = dayHeader.split(" ").filter { it.isNotBlank() }
            val day = parts.firstOrNull().orEmpty()
            val date = parts.getOrNull(1).orEmpty()

            val label = labels.getOrNull(row).orEmpty()
            val tm = TIME_RE.find(label)
            val startTime = tm?.groupValues?.get(1).orEmpty()
            val endTime = tm?.groupValues?.get(2).orEmpty()
            val sm = SEC_RE.find(label)
            var secStart = sm?.groupValues?.get(1)?.toIntOrNull() ?: 0
            var secEnd = sm?.groupValues?.get(2)?.toIntOrNull() ?: 0
            if (secStart == 0) {
                // 节次没解析出来时，用"第X大节"推：一大节 = 1~2 小节
                val blockNo = BLOCK_RE.find(label)?.groupValues?.get(1)?.let { cnToInt(it) }
                if (blockNo != null && blockNo > 0) {
                    secStart = (blockNo - 1) * 2 + 1
                    secEnd = secStart + 1
                }
            }

            for (li in td.select("li.courselists-item")) {
                val name = li.selectFirst(".qz-hasCourse-title")?.text()?.trim().orEmpty()
                if (name.isEmpty()) continue

                var teacher = ""
                var periodText = ""
                var weekText = ""
                var room = ""

                val details = li.select(".qz-hasCourse-detailitem")
                    .map { it.text().trim() }
                    .filter { it.isNotEmpty() }

                for (d in details) {
                    when {
                        d.startsWith("教师") -> teacher = d.substringAfter("：", d.substringAfter(":")).trim()
                        PERIOD_RE.matches(d) -> periodText = d
                        d.contains("周") && d.contains("星期") -> weekText = d
                        room.isEmpty() -> room = d
                    }
                }

                result.add(
                    Course(
                        day = day,
                        date = date,
                        startTime = startTime,
                        endTime = endTime,
                        sectionStart = secStart,
                        sectionEnd = secEnd,
                        name = name,
                        teacher = teacher,
                        periodText = periodText,
                        weekText = weekText,
                        room = room,
                        blockLabel = label
                    )
                )
            }
        }
        return result
    }
}
