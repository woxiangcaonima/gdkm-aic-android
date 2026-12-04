package net.gdkm.aic.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * 本机存储：教学周锚点 + 每周课表缓存。
 *
 * 两个作用：
 * 1. 记住「第 1 周周一」是哪天 —— 从服务端表头解析出来后存下来，
 *    换学期、换设备重登都会重新校准，页面不再依赖硬编码日期。
 * 2. 缓存上一次拿到的课表 —— 打开 App 先显示，不用干等网络；断网也能看。
 *
 * 这里只存课程与日期，不存账号、密码、Cookie。
 */
class LocalStore(context: Context) {

    private val sp = context.getSharedPreferences("aic_local_v1", Context.MODE_PRIVATE)

    fun loadAnchor(): LocalDate? {
        val v = sp.getLong(KEY_ANCHOR, -1L)
        return if (v > 0) LocalDate.ofEpochDay(v) else null
    }

    fun saveAnchor(date: LocalDate) {
        sp.edit().putLong(KEY_ANCHOR, date.toEpochDay()).apply()
    }

    fun saveWeek(week: Int, courses: List<Course>) {
        sp.edit().putString("kb_$week", encode(courses)).apply()
    }

    fun loadWeek(week: Int): List<Course>? {
        val raw = sp.getString("kb_$week", null) ?: return null
        return decode(raw)
    }

    fun clearAll() {
        sp.edit().clear().apply()
    }

    private fun encode(list: List<Course>): String {
        val arr = JSONArray()
        for (c in list) {
            arr.put(
                JSONObject().apply {
                    put("day", c.day)
                    put("date", c.date)
                    put("start", c.startTime)
                    put("end", c.endTime)
                    put("s1", c.sectionStart)
                    put("s2", c.sectionEnd)
                    put("name", c.name)
                    put("teacher", c.teacher)
                    put("period", c.periodText)
                    put("weeks", c.weekText)
                    put("room", c.room)
                    put("block", c.blockLabel)
                }
            )
        }
        return arr.toString()
    }

    private fun decode(raw: String): List<Course>? = runCatching {
        val arr = JSONArray(raw)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Course(
                day = o.optString("day"),
                date = o.optString("date"),
                startTime = o.optString("start"),
                endTime = o.optString("end"),
                sectionStart = o.optInt("s1"),
                sectionEnd = o.optInt("s2"),
                name = o.optString("name"),
                teacher = o.optString("teacher"),
                periodText = o.optString("period"),
                weekText = o.optString("weeks"),
                room = o.optString("room"),
                blockLabel = o.optString("block")
            )
        }
    }.getOrNull()

    companion object {
        private const val KEY_ANCHOR = "week_one_epoch_day"
    }
}
