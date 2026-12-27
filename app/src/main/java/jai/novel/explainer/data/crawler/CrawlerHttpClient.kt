package jai.novel.explainer.data.crawler

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Shared OkHttp client configured for light novel crawling with polite timeouts,
 * realistic browser headers, and retry support for transient network errors.
 */
class CrawlerHttpClient {
    companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
    }

    val okHttp: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(WebViewCookieJar())
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun getString(
        url: String,
        referer: String? = null,
        maxRetries: Int = 2,
        allowCloudflareSolve: Boolean = true
    ): String = withContext(Dispatchers.IO) {
        var lastError: Throwable? = null
        var attemptedCfSolve = false
        for (attempt in 0..maxRetries) {
            try {
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "en-US,en;q=0.9")
                if (!referer.isNullOrBlank()) {
                    reqBuilder.header("Referer", referer)
                }
                okHttp.newCall(reqBuilder.build()).execute().use { response ->
                    val code = response.code
                    val bodyStr = response.body?.string().orEmpty()
                    val isCfBlock = code == 403 || code == 503 || CloudflareSolver.isCloudflareBody(bodyStr)
                    if (isCfBlock && allowCloudflareSolve && !attemptedCfSolve) {
                        attemptedCfSolve = true
                        val solved = CloudflareSolver.requestSolve(url)
                        if (solved) {
                            return@withContext getString(
                                url = url,
                                referer = referer,
                                maxRetries = 1,
                                allowCloudflareSolve = false
                            )
                        }
                        throw IOException("Cloudflare verification cancelled or timed out for ${response.request.url.host}")
                    }
                    if (code == 429 || code in 500..599) {
                        throw IOException("HTTP $code from ${response.request.url.host}")
                    }
                    if (!response.isSuccessful) {
                        throw IOException("HTTP $code: ${response.message}")
                    }
                    return@withContext bodyStr
                }
            } catch (e: IOException) {
                lastError = e
                if (attempt < maxRetries && !attemptedCfSolve) {
                    delay(750L * (attempt + 1))
                }
            }
        }
        throw lastError ?: IOException("Failed to fetch $url")
    }

    suspend fun getDocument(
        url: String,
        referer: String? = null,
        maxRetries: Int = 2
    ): Document {
        val html = getString(url, referer = referer, maxRetries = maxRetries)
        return Jsoup.parse(html, url)
    }

    suspend fun postFormString(
        url: String,
        formParams: Map<String, String>,
        referer: String? = null,
        maxRetries: Int = 1
    ): String = withContext(Dispatchers.IO) {
        var lastError: Throwable? = null
        val body = FormBody.Builder().apply {
            formParams.forEach { (k, v) -> add(k, v) }
        }.build()

        for (attempt in 0..maxRetries) {
            try {
                val reqBuilder = Request.Builder()
                    .url(url)
                    .post(body)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .header("X-Requested-With", "XMLHttpRequest")
                if (!referer.isNullOrBlank()) {
                    reqBuilder.header("Referer", referer)
                }
                okHttp.newCall(reqBuilder.build()).execute().use { response ->
                    if (response.code == 429 || response.code in 500..599) {
                        throw IOException("HTTP ${response.code} from ${response.request.url.host}")
                    }
                    if (!response.isSuccessful) {
                        throw IOException("HTTP ${response.code}: ${response.message}")
                    }
                    return@withContext response.body?.string().orEmpty()
                }
            } catch (e: IOException) {
                lastError = e
                if (attempt < maxRetries) {
                    delay(600L * (attempt + 1))
                }
            }
        }
        throw lastError ?: IOException("Failed to POST $url")
    }

    suspend fun postFormDocument(
        url: String,
        formParams: Map<String, String>,
        referer: String? = null,
        maxRetries: Int = 1
    ): Document {
        val html = postFormString(url, formParams, referer = referer, maxRetries = maxRetries)
        return Jsoup.parse(html, url)
    }

    suspend fun getBytes(
        url: String,
        referer: String? = null
    ): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "image/avif,image/webp,image/apng,image/svg+xml,image/*,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
            if (!referer.isNullOrBlank()) {
                reqBuilder.header("Referer", referer)
            }
            okHttp.newCall(reqBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                response.body?.bytes()
            }
        }.getOrNull()
    }

    suspend fun downloadCoverToFile(
        coverUrl: String,
        target: File,
        referer: String? = null,
        maxWidth: Int = 360
    ): Boolean = withContext(Dispatchers.IO) {
        val bytes = getBytes(coverUrl, referer = referer) ?: return@withContext false
        if (bytes.isEmpty()) return@withContext false
        runCatching {
            val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@runCatching false
            val scaled = if (raw.width > maxWidth) {
                val ratio = maxWidth.toFloat() / raw.width.toFloat()
                val newH = (raw.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(raw, maxWidth, newH, true)
            } else {
                raw
            }
            target.parentFile?.mkdirs()
            target.outputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 86, out)
            }
            if (scaled !== raw) raw.recycle()
            scaled.recycle()
            target.exists() && target.length() > 0L
        }.getOrDefault(false)
    }
}
