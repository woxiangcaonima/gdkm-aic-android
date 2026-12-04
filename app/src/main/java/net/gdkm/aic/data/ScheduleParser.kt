package net.gdkm.aic.data

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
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
 * @param blockLabel   所在大节标签，如"第一大节（01、02小节）08:30~10:00"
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
    /** 落在第几个大节（0 起），用于网格定位 */
    val blockIndex: Int get() = if (sectionStart <= 0) 0 else (sectionStart - 1) / 2
}

/**
 * 强智 jsxsd 课表解析器。
 *
 * 表格结构：
 *   table#timetable
 *     thead th        第 1 列"节次"，其余"周一 11-30"
 *     tbody tr td     首列大节标签，其余各天单元格
 *       div.td-cell > ul.courselists > li.courselists-item
 *         .qz-hasCourse-title      课程名
 *         .qz-hasCourse-detailitem 教师 / 节次 / 周次+星期 / 地点
 *
 * 注意：单元格有 rowspan，跨节课程会占多行；必须做网格映射并按 td 去重，
 * 否则同一门课在解析结果里会重复出现（11 门课会变成 13 条）。
 */
object ScheduleParser {

    private val TIME_RE = Regex("""(\d{1,2}:\d{2})~(\d{1,2}:\d{2})""")
    private val SEC_RE = Regex("""（(\d{2})、(\d{2})小节）""")
    private val PERIOD_RE = Regex("""\d+~\d+节""")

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
            val secStart = sm?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val secEnd = sm?.groupValues?.get(2)?.toIntOrNull() ?: 0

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
