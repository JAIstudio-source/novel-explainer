package jai.novel.explainer.ui.crawler

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import jai.novel.explainer.data.crawler.CrawlerHttpClient
import jai.novel.explainer.ui.theme.LocalReaderPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

private object RemoteCoverCache {
    private val cache = object : LruCache<String, Bitmap>(64) {}

    fun get(url: String): Bitmap? = cache.get(url)
    fun put(url: String, bitmap: Bitmap) {
        cache.put(url, bitmap)
    }

    fun diskFile(context: Context, url: String): File {
        val dir = File(context.cacheDir, "cover_cache").apply { mkdirs() }
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(url.toByteArray())
            .joinToString("") { "%02x".format(it) }
            .take(32)
        return File(dir, "$hash.jpg")
    }
}

/**
 * Remote cover image composable with two-tier caching:
 * 1) In-memory LRU cache (instant across tab switches)
 * 2) Disk cache in `cacheDir/cover_cache` (instant across app restarts)
 */
@Composable
fun RemoteCoverImage(
    url: String?,
    http: CrawlerHttpClient,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalReaderPalette.current
    val context = LocalContext.current
    var bitmap by remember(url) {
        mutableStateOf<ImageBitmap?>(
            url?.let { RemoteCoverCache.get(it)?.asImageBitmap() }
        )
    }

    LaunchedEffect(url) {
        if (url.isNullOrBlank() || bitmap != null) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            RemoteCoverCache.get(url)?.let { return@withContext it }

            // Check disk cache first
            val disk = RemoteCoverCache.diskFile(context, url)
            if (disk.exists() && disk.length() > 0L) {
                val fromDisk = BitmapFactory.decodeFile(disk.absolutePath)
                if (fromDisk != null) {
                    RemoteCoverCache.put(url, fromDisk)
                    return@withContext fromDisk
                }
            }

            // Network fetch with matching Referer, then retry once without Referer if blocked
            val referer = runCatching {
                val uri = java.net.URI(url)
                "${uri.scheme}://${uri.host}/"
            }.getOrNull()
            val bytes = http.getBytes(url, referer = referer)
                ?: http.getBytes(url, referer = null)
                ?: return@withContext null
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
            val scaled = if (decoded.width > 300) {
                val ratio = 300f / decoded.width.toFloat()
                Bitmap.createScaledBitmap(decoded, 300, (decoded.height * ratio).toInt().coerceAtLeast(1), true)
                    .also { if (it !== decoded) decoded.recycle() }
            } else {
                decoded
            }
            runCatching {
                disk.outputStream().use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
                }
            }
            RemoteCoverCache.put(url, scaled)
            scaled
        }
        if (loaded != null) {
            bitmap = loaded.asImageBitmap()
        }
    }

    Box(
        modifier = modifier.background(palette.surfaceElevated),
        contentAlignment = Alignment.Center
    ) {
        val img = bitmap
        if (img != null) {
            Image(
                bitmap = img,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}
