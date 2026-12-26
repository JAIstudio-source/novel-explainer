package jai.novel.explainer.data.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import jai.novel.explainer.core.database.BookFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.StringReader
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.zip.ZipFile

/**
 * Extracts and caches book cover images locally at:
 *   filesDir/books/<bookId>/cover.jpg
 * Supports both EPUB (manifest cover-image / meta cover / filename fallback)
 * and PDF (renders page 1 as a crisp thumbnail via Android's built-in PdfRenderer).
 */
object CoverExtractor {
    private const val COVER_FILENAME = "cover.jpg"
    private const val MAX_COVER_WIDTH = 360

    fun coverFile(context: Context, bookId: String): File =
        File(context.filesDir, "books/$bookId/$COVER_FILENAME")

    suspend fun extractIfMissing(
        context: Context,
        bookId: String,
        sourcePath: String,
        format: BookFormat
    ): File? = withContext(Dispatchers.IO) {
        val target = coverFile(context, bookId)
        if (target.exists() && target.length() > 0L) return@withContext target

        val source = File(sourcePath)
        if (!source.exists()) return@withContext null

        target.parentFile?.mkdirs()
        val ok = runCatching {
            when (format) {
                BookFormat.EPUB -> extractEpubCover(source, target)
                BookFormat.PDF_TEXT, BookFormat.PDF_SCANNED -> renderPdfCover(source, target)
            }
        }.getOrDefault(false)

        if (ok && target.exists() && target.length() > 0L) target else null
    }

    private fun extractEpubCover(epubFile: File, target: File): Boolean {
        ZipFile(epubFile).use { zip ->
            val opfPath = parseContainerOpfPath(zip) ?: return false
            val opfXml = readZipText(zip, opfPath) ?: return false
            val opfDir = opfPath.substringBeforeLast('/', "")

            val coverHref = findCoverHref(opfXml) ?: return false
            val resolved = resolveRelativePath(opfDir, coverHref)
            val entry = zip.getEntry(resolved)
                ?: zip.entries().asSequence().firstOrNull {
                    it.name.equals(resolved, ignoreCase = true)
                }
                ?: return false

            val bytes = zip.getInputStream(entry).use { it.readBytes() }
            if (bytes.isEmpty()) return false

            val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return false
            val scaled = scaleDownIfNeeded(raw, MAX_COVER_WIDTH)
            target.outputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 86, out)
            }
            if (scaled !== raw) raw.recycle()
            scaled.recycle()
            return true
        }
    }

    private fun renderPdfCover(pdfFile: File, target: File): Boolean {
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                if (renderer.pageCount <= 0) return false
                renderer.openPage(0).use { page ->
                    val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                    val w = MAX_COVER_WIDTH
                    val h = (w * aspect).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(AndroidColor.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    target.outputStream().use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                    }
                    bitmap.recycle()
                    return true
                }
            }
        }
    }

    private fun scaleDownIfNeeded(src: Bitmap, maxWidth: Int): Bitmap {
        if (src.width <= maxWidth) return src
        val ratio = maxWidth.toFloat() / src.width.toFloat()
        val newHeight = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, maxWidth, newHeight, true)
    }

    private fun parseContainerOpfPath(zip: ZipFile): String? {
        val xml = readZipText(zip, "META-INF/container.xml") ?: return null
        val parser = newXmlParser(xml)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name.localName() == "rootfile") {
                val fullPath = parser.getAttributeValue(null, "full-path")
                if (!fullPath.isNullOrBlank()) return fullPath
            }
            event = parser.next()
        }
        return null
    }

    private fun findCoverHref(opfXml: String): String? {
        val parser = newXmlParser(opfXml)
        var metaCoverId: String? = null
        val imageItems = mutableListOf<Triple<String, String, String>>() // id, href, props
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name.localName()) {
                    "meta" -> {
                        val name = parser.getAttributeValue(null, "name")
                        if (name.equals("cover", ignoreCase = true)) {
                            metaCoverId = parser.getAttributeValue(null, "content")
                        }
                    }
                    "item" -> {
                        val id = parser.getAttributeValue(null, "id").orEmpty()
                        val href = parser.getAttributeValue(null, "href").orEmpty()
                        val mediaType = parser.getAttributeValue(null, "media-type").orEmpty()
                        val props = parser.getAttributeValue(null, "properties").orEmpty()
                        if (mediaType.startsWith("image/", ignoreCase = true) ||
                            href.endsWith(".jpg", ignoreCase = true) ||
                            href.endsWith(".jpeg", ignoreCase = true) ||
                            href.endsWith(".png", ignoreCase = true) ||
                            href.endsWith(".webp", ignoreCase = true)
                        ) {
                            imageItems += Triple(id, href, props)
                        }
                    }
                }
            }
            event = parser.next()
        }
        if (imageItems.isEmpty()) return null
        // 1. EPUB 3 standard properties="cover-image"
        imageItems.firstOrNull { it.third.contains("cover-image", ignoreCase = true) }?.let { return it.second }
        // 2. EPUB 2 <meta name="cover" content="id"/>
        if (!metaCoverId.isNullOrBlank()) {
            imageItems.firstOrNull { it.first == metaCoverId }?.let { return it.second }
        }
        // 3. Fallback: item id or filename containing "cover"
        imageItems.firstOrNull {
            it.first.contains("cover", ignoreCase = true) || it.second.contains("cover", ignoreCase = true)
        }?.let { return it.second }
        // 4. Last fallback: first image in the manifest
        return imageItems.first().second
    }

    private fun readZipText(zip: ZipFile, path: String): String? {
        val entry = zip.getEntry(path)
            ?: zip.entries().asSequence().firstOrNull { it.name.equals(path, ignoreCase = true) }
            ?: return null
        return zip.getInputStream(entry).bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
    }

    private fun resolveRelativePath(baseDir: String, href: String): String {
        val cleanHref = URLDecoder.decode(href.substringBefore('#'), "UTF-8")
        val combined = if (baseDir.isBlank()) cleanHref else "$baseDir/$cleanHref"
        val parts = mutableListOf<String>()
        for (segment in combined.split('/')) {
            when (segment) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts += segment
            }
        }
        return parts.joinToString("/")
    }

    private fun newXmlParser(xml: String): XmlPullParser {
        return XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }.newPullParser().apply {
            setInput(StringReader(xml))
        }
    }

    private fun String.localName(): String = substringAfterLast(':')
}
