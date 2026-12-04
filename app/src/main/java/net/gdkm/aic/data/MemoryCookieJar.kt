package net.gdkm.aic.data

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.util.concurrent.ConcurrentHashMap

/**
 * 简单内存 CookieJar。
 * 关键：跨域（aic.gdkm.edu.cn / jw.gdkm.edu.cn）都要保存会话，
 * 而且 jw 的会话是走 CAS 票据重新建立的一次独立会话。
 */
class MemoryCookieJar : CookieJar {

    private val store = ConcurrentHashMap<String, MutableList<Cookie>>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val list = store.getOrPut(url.host.lowercase()) { mutableListOf() }
        synchronized(list) {
            for (c in cookies) {
                list.removeAll { it.name == c.name && it.path == c.path }
                list.add(c)
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val list = store[url.host.lowercase()] ?: return emptyList()
        synchronized(list) {
            val now = System.currentTimeMillis()
            list.removeAll { it.expiresAt < now }
            return list.filter { it.matches(url) }
        }
    }

    fun clear() = store.clear()
}
