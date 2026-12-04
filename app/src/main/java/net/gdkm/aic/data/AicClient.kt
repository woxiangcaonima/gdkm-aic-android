package net.gdkm.aic.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URI
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * AIC（CAS 统一身份认证）+ 新教务系统（强智 jsxsd）的请求层。
 *
 * 链路：
 *  1. GET  /cas_server/login?service=https://jw.gdkm.edu.cn/jsxsd/   → 拿 __VIEWSTATE 等隐藏字段 + 种子 Cookie
 *  2. POST /cas_server/login?service=...                             → 302 到 jw?ticket=ST-xxx
 *  3. GET  jw?ticket=...                                             → jw 建立自己的会话（Cookie 自动保存）
 *  4. GET  /jsxsd/framework/xsMainV_new.htmlx                        → 解析 kbjcmsid / 学期
 *  5. GET  /jsxsd/framework/mainV_index_loadkb.htmlx?zc=N&...        → 该周真实课表 HTML
 *
 * 第 5 步按周请求，所以每一周拿到的都是服务器当下的真实课表，
 * 不是从单周快照推算出来的。
 */
class AicClient(private val store: LocalStore? = null) {

    /** 一周的抓取结果：课程 + 由表头反推出的第 1 周周一 */
    data class WeekResult(val courses: List<Course>, val weekOneMonday: LocalDate?)

    private val jar = MemoryCookieJar()

    private val client = OkHttpClient.Builder()
        .cookieJar(jar)
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    /** 课表接口的两个必填参数，从 xsMainV_new 页面里读出来的 */
    private var kbjcmsid: String = ""
    private var semester: String = ""

    private val dayOrder = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    companion object {
        private const val LOGIN_PAGE = "https://aic.gdkm.edu.cn/cas_server/login"
        private const val JW = "https://jw.gdkm.edu.cn"
        private const val REFERER_MAIN = "$JW/jsxsd/framework/xsMainV_new.htmlx?t1=1&ggflag=&jumpid="
        private const val UA =
            "Mozilla/5.0 (Linux; Android 13; Pixel 6) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
    }

    // ---------------- 基础请求 ----------------

    private fun build(url: String, referer: String?): Request.Builder {
        val b = Request.Builder().url(url).header("User-Agent", UA)
        b.header("Accept-Language", "zh-CN,zh;q=0.9")
        if (!referer.isNullOrEmpty()) b.header("Referer", referer)
        return b
    }

    private val jsRedirectHref =
        Regex("""(?:top\.|window\.|parent\.)?location(?:\.href)?\s*=\s*['"]([^'"]+)['"]""")
    private val jsRedirectReplace = Regex("""location\.replace\(\s*['"]([^'"]+)['"]""")
    private val metaRefresh = Regex("""http-equiv=["']refresh["'][^>]*url=([^"'>]+)""")

    /** http 的子系统地址升到 https，免得 Android 把明文请求拦掉 */
    private fun normalize(url: String): String = url
        .replace("http://jw.gdkm.edu.cn", "https://jw.gdkm.edu.cn")
        .replace("http://aic.gdkm.edu.cn", "https://aic.gdkm.edu.cn")

    private fun resolve(base: String, target: String): String =
        if (target.startsWith("http")) target else URI(base).resolve(target).toString()

    private fun findRedirect(text: String): String? =
        jsRedirectHref.find(text)?.groupValues?.get(1)
            ?: jsRedirectReplace.find(text)?.groupValues?.get(1)
            ?: metaRefresh.find(text)?.groupValues?.get(1)?.trim()

    /**
     * 手动跟随跳转。
     *
     * 强智这套系统不总是用 302：没有登录态访问 /jsxsd/ 时，它返回一个 200 的 HTML，
     * 里面用 `location.href='...'` 跳到统一认证。只处理 Location 头会让登录停在那页，
     * 所以这里两种跳法都跟。
     */
    private fun follow(url: String, referer: String? = null, maxHops: Int = 9): String {
        var current = normalize(url)
        var ref = referer
        var hops = 0
        while (hops < maxHops) {
            var nextUrl: String? = null
            var body = ""
            client.newCall(build(current, ref).build()).execute().use { resp ->
                val loc = resp.header("Location")
                val text = resp.body?.string().orEmpty()
                if (resp.code in 300..399 && !loc.isNullOrEmpty()) {
                    nextUrl = resolve(current, loc)
                } else {
                    body = text
                    if (resp.code == 200) {
                        val js = findRedirect(text)
                        if (!js.isNullOrEmpty() && text.length < 8000) {
                            nextUrl = resolve(current, js)
                        }
                    }
                }
            }
            val target = nextUrl
            if (target == null) return body
            ref = current
            current = normalize(target)
            hops++
        }
        return ""
    }

    private fun post(url: String, form: FormBody, referer: String): Triple<Int, String?, String> {
        client.newCall(build(url, referer).post(form).build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            return Triple(resp.code, resp.header("Location"), body)
        }
    }

    // ---------------- 登录 ----------------

    suspend fun login(account: String, password: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            // 1. 登录页：学校这套是 AIC 定制 CAS，登录不带 service，
            //    成功后先落到 /cas_server/AicLogin?ticket=...，再由它分发到各子系统。
            val page = follow(LOGIN_PAGE)
            val doc = Jsoup.parse(page)
            fun hidden(name: String) = doc.selectFirst("input[name=$name]")?.attr("value").orEmpty()

            val viewState = hidden("__VIEWSTATE")
            val eventValidation = hidden("__EVENTVALIDATION")
            val viewStateGen = hidden("__VIEWSTATEGENERATOR").ifEmpty { "F768F88A" }

            check(viewState.isNotEmpty()) {
                "没拿到登录页，先确认手机网络能打开 aic.gdkm.edu.cn"
            }

            // 2. 提交账号密码
            val form = FormBody.Builder()
                .add("__VIEWSTATE", viewState)
                .add("__VIEWSTATEGENERATOR", viewStateGen)
                .add("__EVENTVALIDATION", eventValidation)
                .add("signupInputUserName", account)
                .add("signupInputPassword", password)
                .add("btn_login", "登　录")
                .build()

            val (code, location, body) = post(LOGIN_PAGE, form, LOGIN_PAGE)

            if (code !in 300..399 || location.isNullOrEmpty()) {
                // 服务端失败时会返回 200 + alert('账号或密码错误！')
                val serverText = Regex("""alert\('([^']*)'\)""").find(body)?.groupValues?.get(1)
                throw IllegalStateException(
                    when {
                        !serverText.isNullOrEmpty() -> serverText
                        code == 200 -> "账号或密码错误"
                        else -> "登录失败（HTTP $code）"
                    }
                )
            }

            // 3. 跟随票据进 AIC
            val ticketUrl =
                if (location.startsWith("http")) location else URI(LOGIN_PAGE).resolve(location).toString()
            check(ticketUrl.contains("ticket=")) { "登录没有返回票据，可能学校限制了外部登录来源" }

            val aicHome = follow(ticketUrl, LOGIN_PAGE)
            check(aicHome.isNotEmpty()) { "票据校验失败，AIC 没返回页面" }

            // 4. 用已建立的 AIC 会话触发新教务的 SSO：jw 会自己跳回 CAS 换票
            follow("$JW/jsxsd/", "$JW/")

            // 5. 读课表参数，顺便验证 jw 会话是否真的通了
            val mainHtml = loadMeta()
            check(kbjcmsid.isNotEmpty()) {
                when {
                    mainHtml.isEmpty() -> "新教务没有响应，检查网络或学校是否拦截了校外访问"
                    mainHtml.contains("cas_server") -> "新教务会话没建起来，被弹回统一登录"
                    else -> "教务页面能打开，但没找到课表参数（页面 ${mainHtml.length} 字符）"
                }
            }
        }
    }

    // ---------------- 页面参数 ----------------

    private fun loadMeta(): String {
        val html = follow(REFERER_MAIN, "$JW/jsxsd/framework/xsMainV.htmlx")
        if (html.isEmpty()) return html

        val doc = Jsoup.parse(html)

        // kbjcmsid：当前选中的"节次模式" li 的 data-value
        kbjcmsid = doc.selectFirst("li[name=kbjcmsid].layui-this")?.attr("data-value").orEmpty()
        if (kbjcmsid.isEmpty()) {
            kbjcmsid = Regex("""name="kbjcmsid"[^>]*data-value="([^"]+)"""")
                .find(html)?.groupValues?.get(1).orEmpty()
        }

        // 学期：下拉框里的文本，形如 2026-2027-1
        semester = doc.selectFirst("select[lay-filter=xnxq] option")?.text()?.trim().orEmpty()
        if (semester.isEmpty()) {
            semester = Regex("""xnxq01id="\+"([^"]+)"""")
                .find(html)?.groupValues?.get(1).orEmpty()
        }
        return html
    }

    // ---------------- 课表 ----------------

    /**
     * 拉取某一周的真实课表，并顺手用表头日期校准教学周锚点。
     *
     * 锚点做法：表头写着"周一 11-30"，说明这一周是 11-30 开始；
     * 那么第 1 周周一 = 11-30 − (week − 1) × 7 天。
     * 这样不用硬编码开学日期，换学期也不会错位。
     *
     * @param week 周次，从 1 开始
     */
    suspend fun fetchWeek(week: Int): WeekResult = withContext(Dispatchers.IO) {
        if (kbjcmsid.isEmpty() || semester.isEmpty()) loadMeta()

        val url = "$JW/jsxsd/framework/mainV_index_loadkb.htmlx" +
            "?zc=$week&kbjcmsid=$kbjcmsid&xnxq01id=$semester&xswk=false"

        val html = follow(url, REFERER_MAIN)
        if (html.isEmpty()) throw IllegalStateException("课表为空，可能是登录已过期")
        if (html.contains("cas_server/login") || html.contains("authserver")) {
            throw IllegalStateException("登录已过期，请重新登录")
        }

        val (meta, parsed) = ScheduleParser.parseAll(html)
        val anchor = meta.weekOneMonday(week)
        if (anchor != null) store?.saveAnchor(anchor)

        val courses = parsed.sortedWith(
            compareBy<Course> { dayOrder.indexOf(it.day).let { i -> if (i < 0) 99 else i } }
                .thenBy { it.startTime }
        )
        store?.saveWeek(week, courses)
        WeekResult(courses, anchor)
    }

    /** 本地缓存的某一周（没有就返回 null） */
    fun cachedWeek(week: Int): List<Course>? = store?.loadWeek(week)

    /** 已校准的第 1 周周一 */
    fun weekOneMonday(): LocalDate? = store?.loadAnchor()

    fun clearSession() {
        jar.clear()
        kbjcmsid = ""
        semester = ""
    }
}
