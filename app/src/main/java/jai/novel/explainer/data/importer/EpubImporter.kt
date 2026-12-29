package jai.novel.explainer.data.importer

import jai.novel.explainer.core.database.BookFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.StringReader
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.zip.ZipFile

class EpubImporter : BookImporter {

    companion object {
        private val nonStoryHrefRegex = Regex(
            pattern = "(?:^|[/\\\\._-])(cover|titlepage|title|halftitle|copyright|colophon|imprint|legal|credits?|dedication|acknowledg(e)?ments?|toc|contents|about[-_]?the[-_]?(?:author|publisher|translator)|also[-_]?by|frontmatter|backmatter|newsletter|bonus[-_]?preview)(?:$|[/\\\\._-])",
            option = RegexOption.IGNORE_CASE
        )

        private val nonStoryEpubTypes = setOf(
            "cover",
            "titlepage",
            "halftitlepage",
            "copyright-page",
            "colophon",
            "imprint",
            "dedication",
            "acknowledgments",
            "acknowledgements",
            "toc",
            "frontmatter",
            "backmatter",
            "contributors",
            "credits"
        )
    }

    override suspend fun importBook(
        bookId: String,
        sourcePath: String,
        fallbackTitle: String
    ): ImportedBook = withContext(Dispatchers.IO) {
        val file = File(sourcePath)
        require(file.exists()) { "EPUB file not found: $sourcePath" }

        ZipFile(file).use { zip ->
            val opfPath = parseContainerOpfPath(zip)
                ?: throw IllegalArgumentException("Invalid EPUB: missing OPF rootfile in META-INF/container.xml")
            val opfXml = readZipText(zip, opfPath)
                ?: throw IllegalArgumentException("Invalid EPUB: could not read OPF at $opfPath")
            val opfDir = opfPath.substringBeforeLast('/', "")

            val packageData = parseOpf(opfXml)
            val title = packageData.title?.takeIf { it.isNotBlank() } ?: fallbackTitle
            val author = packageData.author?.takeIf { it.isNotBlank() }

            val rawChapters = mutableListOf<RawChapter>()
            var chapterIdx = 0

            for (idref in packageData.spineIdRefs) {
                val manifestItem = packageData.manifest[idref] ?: continue
                if (manifestItem.properties.contains("nav")) continue
                if (!manifestItem.mediaType.contains("html", ignoreCase = true) &&
                    !manifestItem.href.endsWith(".xhtml", ignoreCase = true) &&
                    !manifestItem.href.endsWith(".html", ignoreCase = true)
                ) continue
                if (nonStoryHrefRegex.containsMatchIn(manifestItem.href)) continue

                val resolvedPath = resolveRelativePath(opfDir, manifestItem.href)
                val xhtml = readZipText(zip, resolvedPath) ?: continue

                val (chapterTitle, paragraphs) = extractChapterContent(xhtml, title, author)
                if (paragraphs.isEmpty()) continue

                rawChapters += RawChapter(
                    index = chapterIdx++,
                    title = chapterTitle ?: "Chapter ${chapterIdx}",
                    paragraphs = paragraphs
                )
            }

            if (rawChapters.isEmpty()) {
                throw IllegalArgumentException("No readable text chapters found in EPUB.")
            }

            val paginated = PagePaginator.paginate(rawChapters)
            val totalPages = paginated.maxOfOrNull { it.pageNumber } ?: 1

            ImportedBook(
                id = bookId,
                title = title,
                author = author,
                format = BookFormat.EPUB,
                sourcePath = sourcePath,
                totalChapters = rawChapters.size,
                totalPages = totalPages,
                paragraphs = paginated
            )
        }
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

    private data class ManifestItem(
        val id: String,
        val href: String,
        val mediaType: String,
        val properties: String
    )

    private data class OpfPackage(
        val title: String?,
        val author: String?,
        val manifest: Map<String, ManifestItem>,
        val spineIdRefs: List<String>
    )

    private fun parseOpf(xml: String): OpfPackage {
        val parser = newXmlParser(xml)
        var title: String? = null
        var author: String? = null
        val manifest = mutableMapOf<String, ManifestItem>()
        val spine = mutableListOf<String>()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name.localName()) {
                    "title" -> if (title == null) title = safeNextText(parser)
                    "creator" -> if (author == null) author = safeNextText(parser)
                    "item" -> {
                        val id = parser.getAttributeValue(null, "id")
                        val href = parser.getAttributeValue(null, "href")
                        val mediaType = parser.getAttributeValue(null, "media-type").orEmpty()
                        val props = parser.getAttributeValue(null, "properties").orEmpty()
                        if (!id.isNullOrBlank() && !href.isNullOrBlank()) {
                            manifest[id] = ManifestItem(id, href, mediaType, props)
                        }
                    }
                    "itemref" -> {
                        val idref = parser.getAttributeValue(null, "idref")
                        val linear = parser.getAttributeValue(null, "linear")
                        if (!idref.isNullOrBlank() && linear != "no") {
                            spine += idref
                        }
                    }
                }
            }
            event = parser.next()
        }

        return OpfPackage(title, author, manifest, spine)
    }

    private fun extractChapterContent(
        xhtml: String,
        bookTitle: String?,
        author: String?
    ): Pair<String?, List<String>> {
        val doc = Jsoup.parse(xhtml)
        val body = doc.body() ?: return null to emptyList()

        // Skip EPUB semantic front-matter / copyright / credits / TOC pages.
        val bodyEpubType = body.attr("epub:type").lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (bodyEpubType.any { it in nonStoryEpubTypes }) {
            return null to emptyList()
        }

        doc.select(
            "script, style, nav, footer, header, sup.footnote, .pagenum, " +
                ".copyright, .copyright-page, .colophon, .credits, .author-note, .translator-note, .isbn"
        ).remove()
        doc.select("[epub\\:type]").forEach { el ->
            val types = el.attr("epub:type").lowercase().split(Regex("\\s+"))
            if (types.any { it in nonStoryEpubTypes }) el.remove()
        }

        val heading = body.selectFirst("h1, h2, h3, h4")?.text()?.let { TextCleaner.cleanParagraph(it) }
        val chapterTitle = heading?.takeIf { it.isNotBlank() }
            ?: doc.title()?.takeIf { it.isNotBlank() }

        val rawBlocks = mutableListOf<String>()
        val blockElements = body.select("p, blockquote")
        if (blockElements.isNotEmpty()) {
            for (el in blockElements) {
                if (isNestedInsideSameBlock(el)) continue
                rawBlocks += el.text()
            }
        } else {
            // Fallback for EPUBs that wrap paragraphs in plain <div> elements
            body.select("div").forEach { div ->
                if (div.children().none { it.tagName() in setOf("div", "p", "h1", "h2", "h3", "h4") }) {
                    rawBlocks += div.text()
                }
            }
        }

        if (TextCleaner.isFrontOrBackMatterSection(chapterTitle, rawBlocks, bookTitle = bookTitle, author = author)) {
            return chapterTitle to emptyList()
        }

        val cleaned = TextCleaner.cleanChapterParagraphs(
            rawParagraphs = rawBlocks,
            bookTitle = bookTitle,
            chapterTitle = chapterTitle
        )
        return chapterTitle to cleaned
    }

    private fun isNestedInsideSameBlock(el: Element): Boolean {
        var parent = el.parent()
        while (parent != null) {
            if (parent.tagName() == "p" || parent.tagName() == "blockquote") return true
            parent = parent.parent()
        }
        return false
    }

    private fun resolveRelativePath(baseDir: String, rawHref: String): String {
        val decoded = runCatching {
            URLDecoder.decode(rawHref.substringBefore('#'), StandardCharsets.UTF_8.name())
        }.getOrDefault(rawHref.substringBefore('#'))

        val combined = if (baseDir.isEmpty()) decoded else "$baseDir/$decoded"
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

    private fun readZipText(zip: ZipFile, path: String): String? {
        val entry = zip.getEntry(path)
            ?: zip.entries().asSequence().firstOrNull { it.name.equals(path, ignoreCase = true) }
            ?: return null
        return zip.getInputStream(entry).bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
    }

    private fun newXmlParser(xml: String): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newPullParser().apply { setInput(StringReader(xml)) }
    }

    private fun safeNextText(parser: XmlPullParser): String? =
        runCatching { parser.nextText()?.trim() }.getOrNull()

    private fun String.localName(): String = substringAfter(':')
}
