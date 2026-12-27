package jai.novel.explainer.data.crawler

import android.webkit.CookieManager
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/**
 * OkHttp [CookieJar] backed by Android's [CookieManager] so cookies obtained
 * by solving Cloudflare challenges in WebView are automatically shared with
 * every crawler request (HTML, AJAX, and cover downloads).
 */
class WebViewCookieJar : CookieJar {
    private val cookieManager: CookieManager?
        get() = runCatching { CookieManager.getInstance() }.getOrNull()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val cm = cookieManager ?: return
        val urlString = url.toString()
        for (cookie in cookies) {
            runCatching {
                cm.setCookie(urlString, cookie.toString())
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val cm = cookieManager ?: return emptyList()
        val raw = runCatching { cm.getCookie(url.toString()) }.getOrNull()
            ?: return emptyList()
        if (raw.isBlank()) return emptyList()

        return raw.split(';')
            .mapNotNull { part ->
                val trimmed = part.trim()
                if (trimmed.isEmpty()) return@mapNotNull null
                Cookie.parse(url, trimmed)
            }
    }
}
