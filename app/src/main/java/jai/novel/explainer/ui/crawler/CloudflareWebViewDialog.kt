package jai.novel.explainer.ui.crawler

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import jai.novel.explainer.data.crawler.CloudflareChallengeRequest
import jai.novel.explainer.data.crawler.CloudflareSolver
import jai.novel.explainer.data.crawler.CrawlerHttpClient
import jai.novel.explainer.ui.theme.LocalReaderPalette

/**
 * In-app WebView dialog automatically displayed when a source triggers a
 * Cloudflare verification challenge. Once verified (auto-solved or user tap),
 * cookies are flushed to [CookieManager] and OkHttp retries seamlessly.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CloudflareWebViewDialog(
    request: CloudflareChallengeRequest
) {
    val palette = LocalReaderPalette.current
    var progress by remember { mutableIntStateOf(0) }
    var statusText by remember { mutableStateOf("Verifying ${request.host}…") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { webViewRef?.destroy() }
        }
    }

    Dialog(
        onDismissRequest = { CloudflareSolver.completeChallenge(false) },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.background,
            border = BorderStroke(1.dp, palette.divider),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 28.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Site Verification",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(
                        onClick = {
                            runCatching { CookieManager.getInstance().flush() }
                            CloudflareSolver.completeChallenge(true)
                        }
                    ) {
                        Text("Done", color = palette.accent, fontWeight = FontWeight.SemiBold)
                    }
                    IconButton(onClick = { CloudflareSolver.completeChallenge(false) }) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Cancel",
                            tint = palette.textSecondary
                        )
                    }
                }
                if (progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        color = palette.accent,
                        trackColor = palette.surfaceElevated,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    factory = { ctx ->
                        val cm = CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        WebView(ctx).apply {
                            webViewRef = this
                            cm.setAcceptThirdPartyCookies(this, true)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.userAgentString = CrawlerHttpClient.USER_AGENT
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    val title = view?.title.orEmpty()
                                    val cookies = runCatching { cm.getCookie(url ?: request.url).orEmpty() }.getOrDefault("")
                                    val looksStillChallenged = title.contains("Just a moment", ignoreCase = true) ||
                                        title.contains("Attention Required", ignoreCase = true) ||
                                        title.isBlank()
                                    if (!looksStillChallenged && (cookies.contains("cf_clearance") || cookies.isNotEmpty())) {
                                        runCatching { cm.flush() }
                                        statusText = "Verified! Returning…"
                                        CloudflareSolver.completeChallenge(true)
                                    } else {
                                        statusText = "Complete check if prompted, then tap Done"
                                    }
                                }
                            }
                            loadUrl(request.url)
                        }
                    }
                )
            }
        }
    }
}
