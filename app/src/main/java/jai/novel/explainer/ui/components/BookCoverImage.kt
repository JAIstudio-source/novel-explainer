package jai.novel.explainer.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import jai.novel.explainer.core.database.BookFormat
import jai.novel.explainer.data.importer.CoverExtractor
import jai.novel.explainer.ui.theme.LocalReaderPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object CoverMemoryCache {
    private val cache = object : LruCache<String, Bitmap>(24) {}

    fun get(bookId: String): Bitmap? = cache.get(bookId)?.takeIf { !it.isRecycled }

    fun put(bookId: String, bitmap: Bitmap) {
        cache.put(bookId, bitmap)
    }
}

@Composable
fun BookCoverImage(
    bookId: String,
    title: String,
    sourcePath: String,
    format: BookFormat,
    width: Dp = 54.dp,
    height: Dp = 76.dp,
    cornerRadius: Dp = 10.dp,
    modifier: Modifier = Modifier
) {
    val palette = LocalReaderPalette.current
    val context = LocalContext.current
    var bitmap by remember(bookId) { mutableStateOf(CoverMemoryCache.get(bookId)) }

    LaunchedEffect(bookId, sourcePath) {
        if (bitmap == null) {
            val loaded = withContext(Dispatchers.IO) {
                val file = CoverExtractor.extractIfMissing(
                    context = context,
                    bookId = bookId,
                    sourcePath = sourcePath,
                    format = format
                )
                file?.let { BitmapFactory.decodeFile(it.absolutePath) }
            }
            if (loaded != null) {
                CoverMemoryCache.put(bookId, loaded)
                bitmap = loaded
            }
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
    val current = bitmap

    Box(
        modifier = modifier
            .size(width = width, height = height)
            .clip(shape)
            .border(1.dp, palette.divider, shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        palette.accentSoft,
                        palette.surfaceElevated
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        if (current != null) {
            Image(
                bitmap = current.asImageBitmap(),
                contentDescription = "$title cover",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = title.take(1).uppercase(),
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                color = palette.accent,
                style = MaterialTheme.typography.headlineSmall
            )
        }
    }
}
