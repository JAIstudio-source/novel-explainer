package jai.novel.explainer.data.crawler

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

data class CloudflareChallengeRequest(
    val url: String,
    val host: String
)

/**
 * Coordinates app-managed Cloudflare challenge solving.
 * When [CrawlerHttpClient] hits a 403/503 or JS challenge page, it suspends here
 * and emits [pendingChallenge]. The UI displays an in-app WebView dialog that
 * solves the challenge, flushes cookies to [android.webkit.CookieManager], and
 * calls [completeChallenge] so OkHttp automatically retries with the valid session.
 */
object CloudflareSolver {
    private val mutex = Mutex()
    private val _pendingChallenge = MutableStateFlow<CloudflareChallengeRequest?>(null)
    val pendingChallenge: StateFlow<CloudflareChallengeRequest?> = _pendingChallenge.asStateFlow()

    @Volatile
    private var currentDeferred: CompletableDeferred<Boolean>? = null

    fun isCloudflareBody(html: String): Boolean {
        if (html.isBlank()) return false
        return html.contains("Just a moment...", ignoreCase = true) ||
            html.contains("cf-browser-verification", ignoreCase = true) ||
            html.contains("cdn-cgi/challenge-platform", ignoreCase = true) &&
            html.contains("<title>Just a moment", ignoreCase = true)
    }

    suspend fun requestSolve(url: String, timeoutMs: Long = 90_000L): Boolean {
        return mutex.withLock {
            val host = runCatching { java.net.URI(url).host.orEmpty() }.getOrDefault(url)
            val deferred = CompletableDeferred<Boolean>()
            currentDeferred = deferred
            _pendingChallenge.value = CloudflareChallengeRequest(url = url, host = host)

            try {
                withTimeoutOrNull(timeoutMs) { deferred.await() } ?: false
            } finally {
                if (currentDeferred === deferred) {
                    currentDeferred = null
                }
                _pendingChallenge.value = null
            }
        }
    }

    fun completeChallenge(solved: Boolean) {
        currentDeferred?.complete(solved)
        currentDeferred = null
        _pendingChallenge.value = null
    }
}
