package com.example.domain.parser

import androidx.core.text.HtmlCompat
import com.example.domain.model.ArticleContentBlock
import com.example.domain.model.ArticleInlineLink
import com.example.domain.model.ArticleRichText
import com.example.domain.model.ArticleTableCell
import com.example.domain.model.ArticleTableRow
import com.example.domain.model.JobDetailSections
import com.example.utils.UrlValidator
import java.util.Locale

object HtmlArticleParser {

    private val unsafePairedTagRegex = Regex(
        "<(script|style|iframe|noscript|svg|form|object|embed)[^>]*>.*?</\\1>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val unsafeSingleTagRegex = Regex(
        "<(script|iframe|object|embed|input|button)[^>]*/?>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val headingRegex = Regex(
        "<h([1-6])[^>]*>(.*?)</h\\1>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val paragraphRegex = Regex(
        "<p[^>]*>(.*?)</p>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val blockquoteRegex = Regex(
        "<blockquote[^>]*>(.*?)</blockquote>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val figureRegex = Regex(
        "<figure[^>]*>(.*?)</figure>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val figcaptionRegex = Regex(
        "<figcaption[^>]*>(.*?)</figcaption>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val imgTagRegex = Regex(
        "<img[^>]+>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val imgAttrRegex = Regex(
        "(data-lazy-src|data-src|data-orig-file|src)\\s*=\\s*[\"']([^\"']+)[\"']",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val listRegex = Regex(
        "<(ul|ol)[^>]*>(.*?)</\\1>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val listItemRegex = Regex(
        "<li[^>]*>(.*?)</li>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val tableRegex = Regex(
        "<table[^>]*>(.*?)</table>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val tableRowRegex = Regex(
        "<tr[^>]*>(.*?)</tr>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val tableCellWithTagRegex = Regex(
        "<(t[dh])[^>]*>(.*?)</\\1>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val anchorRegex = Regex(
        "<a[^>]+href\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>(.*?)</a>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val wpButtonRegex = Regex(
        "<a[^>]*class\\s*=\\s*[\"'][^\"']*wp-block-button__link[^\"']*[\"'][^>]*href\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>(.*?)</a>|<a[^>]*href\\s*=\\s*[\"']([^\"']+)[\"'][^>]*class\\s*=\\s*[\"'][^\"']*wp-block-button__link[^\"']*[\"'][^>]*>(.*?)</a>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val numericEntityRegex = Regex("&#(\\d+);")
    private val hexEntityRegex = Regex("&#x([0-9a-fA-F]+);")

    private val genericLinkLabels = setOf(
        "click here", "apply here", "apply now", "apply online", "download", "download pdf",
        "visit", "visit here", "open", "view", "view pdf", "check here", "link", "official link"
    )

    fun sanitizeHtml(html: String?): String {
        if (html.isNullOrBlank()) return ""
        return unsafeSingleTagRegex.replace(unsafePairedTagRegex.replace(html, ""), "")
    }

    fun stripHtml(html: String?): String {
        if (html.isNullOrBlank()) return ""
        val cleaned = sanitizeHtml(html)
        val plain = try {
            HtmlCompat.fromHtml(cleaned, HtmlCompat.FROM_HTML_MODE_COMPACT).toString()
        } catch (_: Throwable) {
            decodeJvmFallback(cleaned)
        }
        return normalizeWhitespace(plain)
    }

    private fun decodeJvmFallback(cleaned: String): String {
        val stripped = cleaned
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("</(p|div|li|tr|h[1-6])>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&")
            .replace("&nbsp;", " ")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&rsquo;", "’")
            .replace("&lsquo;", "‘")
            .replace("&rdquo;", "”")
            .replace("&ldquo;", "“")
            .replace("&ndash;", "–")
            .replace("&mdash;", "—")
            .replace("&hellip;", "…")
            .replace("&times;", "×")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
        val withDec = numericEntityRegex.replace(stripped) { m ->
            m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
        }
        return hexEntityRegex.replace(withDec) { m ->
            m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: m.value
        }
    }

    private fun normalizeWhitespace(input: String): String =
        input
            .replace('\u00A0', ' ')
            .replace(Regex("[ \\t\\x0B\\f\\r]+"), " ")
            .replace(Regex("\\s+([,.;:!?])"), "$1")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()

    fun firstImageUrl(html: String?): String? {
        if (html.isNullOrBlank()) return null
        val safeHtml = sanitizeHtml(html)
        imgTagRegex.findAll(safeHtml).forEach { match ->
            val candidate = extractBestImageUrl(match.value)
            if (candidate != null) return candidate
        }
        return null
    }

    /**
     * Parses an HTML fragment (such as a paragraph, list item, or blockquote) into plain text
     * plus exact character spans for every valid, sanitized HTTP(S) `<a href>` hyperlink.
     */
    fun parseRichText(htmlFragment: String): ArticleRichText {
        val safeFragment = sanitizeHtml(htmlFragment)
        val matches = anchorRegex.findAll(safeFragment).toList()
        if (matches.isEmpty()) {
            return ArticleRichText(text = stripHtml(safeFragment))
        }

        val sb = StringBuilder()
        val links = mutableListOf<ArticleInlineLink>()
        var cursor = 0

        for (match in matches) {
            if (match.range.first > cursor) {
                val beforeHtml = safeFragment.substring(cursor, match.range.first)
                appendSegment(sb, beforeHtml)
            }

            val rawUrl = match.groupValues[1].trim()
            val label = stripHtml(match.groupValues[2]).replace("\n", " ").trim()
            val safeUrl = UrlValidator.sanitizeUrl(rawUrl)

            if (label.isNotBlank()) {
                val needsLeadingSpace = sb.isNotEmpty() &&
                    !sb.last().isWhitespace() &&
                    sb.last() !in setOf('(', '[', '"', '“', '‘', '/')
                if (needsLeadingSpace) sb.append(' ')

                val start = sb.length
                sb.append(label)
                val end = sb.length
                if (safeUrl != null && end > start) {
                    links.add(ArticleInlineLink(label = label, url = safeUrl, start = start, end = end))
                }
            }
            cursor = match.range.last + 1
        }

        if (cursor < safeFragment.length) {
            appendSegment(sb, safeFragment.substring(cursor))
        }

        val rawText = sb.toString()
        val leadingTrim = rawText.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) rawText.length else it }
        val trimmed = rawText.trim()
        val adjustedLinks = links.mapNotNull { link ->
            val s = (link.start - leadingTrim).coerceIn(0, trimmed.length)
            val e = (link.end - leadingTrim).coerceIn(0, trimmed.length)
            if (e > s) link.copy(start = s, end = e) else null
        }
        return ArticleRichText(text = trimmed, links = adjustedLinks)
    }

    private fun appendSegment(sb: StringBuilder, htmlSegment: String) {
        val plain = stripHtml(htmlSegment)
        if (plain.isBlank()) return
        val startsWithPunctuation = plain.first() in setOf(',', '.', ';', ':', '!', '?', ')', ']', '”', '’')
        val needsSpace = sb.isNotEmpty() &&
            !sb.last().isWhitespace() &&
            !startsWithPunctuation &&
            sb.last() !in setOf('(', '[', '“', '‘')
        if (needsSpace) sb.append(' ')
        sb.append(plain)
    }

    fun parseJobArticle(html: String?): JobDetailSections {
        if (html.isNullOrBlank()) return JobDetailSections()
        val safeHtml = sanitizeHtml(html)
        val blocks = extractContentBlocks(safeHtml)

        val candidates = collectLinkCandidates(blocks, safeHtml)
        val applyUrl = selectApplyOnlineUrl(candidates)
        val notificationUrl = selectOfficialNotificationUrl(candidates)
        val officialWebsiteUrl = selectOfficialWebsiteUrl(candidates, applyUrl, notificationUrl)

        val importantDates = mutableListOf<String>()
        val vacancyDetails = mutableListOf<String>()
        val eligibility = mutableListOf<String>()
        val ageLimit = mutableListOf<String>()
        val applicationFee = mutableListOf<String>()
        val selectionProcess = mutableListOf<String>()
        val howToApply = mutableListOf<String>()

        var currentBucket: MutableList<String>? = null

        for (block in blocks) {
            when (block) {
                is ArticleContentBlock.Heading -> {
                    val lower = block.text.lowercase(Locale.ENGLISH)
                    currentBucket = when {
                        "important link" in lower || "useful link" in lower || "overview" in lower || "summary" in lower || "quick link" in lower -> null
                        "important date" in lower || "last date" in lower || "exam date" in lower || "application date" in lower || "schedule" in lower -> importantDates
                        "vacancy" in lower || "post detail" in lower || "name of post" in lower || "total post" in lower || "post wise" in lower -> vacancyDetails
                        "age limit" in lower || "age criteria" in lower || "age relaxation" in lower -> ageLimit
                        "eligib" in lower || "qualif" in lower || "education" in lower -> eligibility
                        "application fee" in lower || "exam fee" in lower || "fee detail" in lower || "fees" in lower || "registration fee" in lower -> applicationFee
                        "selection" in lower || "exam pattern" in lower || "recruitment process" in lower || "mode of selection" in lower -> selectionProcess
                        "how to apply" in lower || "application process" in lower || "steps to apply" in lower || "apply online" in lower -> howToApply
                        else -> null
                    }
                }
                is ArticleContentBlock.Paragraph -> {
                    routeLineToBucket(
                        line = block.text,
                        currentBucket = currentBucket,
                        importantDates = importantDates,
                        vacancyDetails = vacancyDetails,
                        eligibility = eligibility,
                        ageLimit = ageLimit,
                        applicationFee = applicationFee,
                        selectionProcess = selectionProcess,
                        howToApply = howToApply
                    )
                }
                is ArticleContentBlock.BulletList -> {
                    block.items.forEach { item ->
                        routeLineToBucket(
                            line = item.text,
                            currentBucket = currentBucket,
                            importantDates = importantDates,
                            vacancyDetails = vacancyDetails,
                            eligibility = eligibility,
                            ageLimit = ageLimit,
                            applicationFee = applicationFee,
                            selectionProcess = selectionProcess,
                            howToApply = howToApply
                        )
                    }
                }
                is ArticleContentBlock.KeyValueTable -> {
                    block.rows.forEach { row ->
                        if (row.isHeader) return@forEach
                        // Skip "Important Links" style rows where value is just "Click Here" / "Download PDF"
                        val lowerVal = row.value.lowercase(Locale.ENGLISH).trim()
                        if (row.actionUrl != null && (lowerVal.isEmpty() || lowerVal in genericLinkLabels)) {
                            return@forEach
                        }
                        val formatted = if (row.value.isNotBlank()) "${row.label}: ${row.value}" else row.label
                        routeLineToBucket(
                            line = formatted,
                            currentBucket = currentBucket,
                            importantDates = importantDates,
                            vacancyDetails = vacancyDetails,
                            eligibility = eligibility,
                            ageLimit = ageLimit,
                            applicationFee = applicationFee,
                            selectionProcess = selectionProcess,
                            howToApply = howToApply
                        )
                    }
                }
                is ArticleContentBlock.DataTable -> {
                    val target = currentBucket
                    if (target != null && target.size < 6) {
                        block.rows.take((6 - target.size).coerceAtLeast(0)).forEach { cells ->
                            val summary = cells.mapNotNull { c ->
                                val t = c.text.trim()
                                if (t.isBlank() || (c.actionUrl != null && t.lowercase(Locale.ENGLISH) in genericLinkLabels)) null else t
                            }.joinToString(" • ")
                            if (summary.length in 5..320) {
                                target.add(summary)
                            }
                        }
                    }
                }
                is ArticleContentBlock.InlineImage,
                is ArticleContentBlock.CalloutQuote,
                is ArticleContentBlock.ActionLink -> Unit
            }
        }

        return JobDetailSections(
            importantDates = importantDates.distinct().take(6),
            vacancyDetails = vacancyDetails.distinct().take(6),
            eligibility = eligibility.distinct().take(6),
            ageLimit = ageLimit.distinct().take(5),
            applicationFee = applicationFee.distinct().take(5),
            selectionProcess = selectionProcess.distinct().take(5),
            howToApply = howToApply.distinct().take(6),
            officialNotificationUrl = notificationUrl,
            applyOnlineUrl = applyUrl,
            officialWebsiteUrl = officialWebsiteUrl,
            contentBlocks = blocks
        )
    }

    private fun routeLineToBucket(
        line: String,
        currentBucket: MutableList<String>?,
        importantDates: MutableList<String>,
        vacancyDetails: MutableList<String>,
        eligibility: MutableList<String>,
        ageLimit: MutableList<String>,
        applicationFee: MutableList<String>,
        selectionProcess: MutableList<String>,
        howToApply: MutableList<String>
    ) {
        if (line.length !in 4..360) return
        val lower = line.lowercase(Locale.ENGLISH)

        // Dedicated Age Limit override even when inside an Eligibility or Overview section
        if (isAgeLimitLine(lower) && currentBucket !== ageLimit) {
            if (ageLimit.size < 5) ageLimit.add(line)
            return
        }

        if (currentBucket != null) {
            if (currentBucket.size < 7) currentBucket.add(line)
            return
        }

        when {
            ("last date" in lower || "starting date" in lower || "exam date" in lower || "closing date" in lower || "apply start" in lower) && importantDates.size < 5 ->
                importantDates.add(line)
            ("total vacanc" in lower || "total post" in lower || "no. of post" in lower || "number of post" in lower || "name of post" in lower) && vacancyDetails.size < 5 ->
                vacancyDetails.add(line)
            isAgeLimitLine(lower) && ageLimit.size < 5 ->
                ageLimit.add(line)
            ("qualification" in lower || "eligibility" in lower || "educational" in lower) && eligibility.size < 5 ->
                eligibility.add(line)
            ("application fee" in lower || "exam fee" in lower || "registration fee" in lower) && applicationFee.size < 4 ->
                applicationFee.add(line)
            ("selection process" in lower || "written test" in lower || "written exam" in lower || "interview" in lower) && selectionProcess.size < 4 ->
                selectionProcess.add(line)
            ("how to apply" in lower || "apply online through" in lower || "send their application" in lower) && howToApply.size < 4 ->
                howToApply.add(line)
        }
    }

    private fun isAgeLimitLine(lower: String): Boolean =
        "age limit" in lower ||
            "age relaxation" in lower ||
            "minimum age" in lower ||
            "maximum age" in lower ||
            "upper age" in lower ||
            "lower age" in lower ||
            "age criteria" in lower ||
            lower.startsWith("age:") ||
            lower.startsWith("age :")

    private data class LinkCandidate(
        val contextText: String,
        val url: String,
        val priority: Int
    )

    private fun collectLinkCandidates(blocks: List<ArticleContentBlock>, html: String): List<LinkCandidate> {
        val result = mutableListOf<LinkCandidate>()
        // Priority 1: Table rows (Important Links tables in NEToday posts)
        blocks.forEach { block ->
            when (block) {
                is ArticleContentBlock.KeyValueTable -> {
                    block.rows.forEach { row ->
                        val url = row.actionUrl ?: return@forEach
                        result.add(LinkCandidate("${row.label} ${row.value}", url, priority = 1))
                    }
                }
                is ArticleContentBlock.DataTable -> {
                    block.rows.forEach { row ->
                        val rowTitle = row.firstOrNull()?.text.orEmpty()
                        row.forEachIndexed { colIndex, cell ->
                            val url = cell.actionUrl ?: return@forEachIndexed
                            val header = block.headers.getOrNull(colIndex).orEmpty()
                            result.add(LinkCandidate("$rowTitle $header ${cell.text}", url, priority = 1))
                        }
                    }
                }
                is ArticleContentBlock.ActionLink -> {
                    result.add(LinkCandidate(block.label, block.url, priority = 2))
                }
                else -> Unit
            }
        }
        // Priority 3: All inline anchors
        anchorRegex.findAll(html).forEach { match ->
            val safeUrl = UrlValidator.sanitizeUrl(match.groupValues[1].trim()) ?: return@forEach
            val label = stripHtml(match.groupValues[2]).trim()
            if (label.isNotBlank()) {
                result.add(LinkCandidate(label, safeUrl, priority = 3))
            }
        }
        return result
            .filterNot { UrlValidator.isSocialOrCommunityUrl(it.url) }
            .sortedBy { it.priority }
    }

    private fun selectApplyOnlineUrl(candidates: List<LinkCandidate>): String? {
        fun matchesApply(c: LinkCandidate): Boolean {
            val combined = "${c.contextText} ${c.url}".lowercase(Locale.ENGLISH)
            val isPdf = c.url.lowercase(Locale.ENGLISH).substringBefore("?").endsWith(".pdf")
            val isNotificationOnly = "notification" in c.contextText.lowercase(Locale.ENGLISH) ||
                "advertisement" in c.contextText.lowercase(Locale.ENGLISH)
            return !isPdf && !isNotificationOnly && (
                "apply online" in combined ||
                    "apply now" in combined ||
                    "apply link" in combined ||
                    "online application" in combined ||
                    "registration" in combined ||
                    "online form" in combined ||
                    "application form" in combined ||
                    ("apply" in c.contextText.lowercase(Locale.ENGLISH) && "how to apply" !in c.contextText.lowercase(Locale.ENGLISH))
                )
        }
        // Always require external destination for Apply Online (never link back to a netoday.in blog post)
        return candidates.firstOrNull { UrlValidator.isExternalToNetoday(it.url) && matchesApply(it) }?.url
    }

    private fun selectOfficialNotificationUrl(candidates: List<LinkCandidate>): String? {
        fun isPdf(url: String): Boolean = url.lowercase(Locale.ENGLISH).substringBefore("?").endsWith(".pdf")
        fun matchesNotification(c: LinkCandidate): Boolean {
            val lowerCtx = c.contextText.lowercase(Locale.ENGLISH)
            return "notification" in lowerCtx ||
                "advertisement" in lowerCtx ||
                "advt" in lowerCtx ||
                "official notice" in lowerCtx ||
                "recruitment notice" in lowerCtx ||
                "brochure" in lowerCtx ||
                isPdf(c.url)
        }
        // Prefer external notification links or direct PDF files (even if PDF is hosted on netoday.in uploads)
        return candidates.firstOrNull {
            (UrlValidator.isExternalToNetoday(it.url) || isPdf(it.url)) && matchesNotification(it)
        }?.url
    }

    private fun selectOfficialWebsiteUrl(
        candidates: List<LinkCandidate>,
        applyUrl: String?,
        notificationUrl: String?
    ): String? {
        return candidates.firstOrNull { c ->
            if (!UrlValidator.isExternalToNetoday(c.url)) return@firstOrNull false
            if (c.url == applyUrl || c.url == notificationUrl) return@firstOrNull false
            val lowerCtx = c.contextText.lowercase(Locale.ENGLISH)
            "official website" in lowerCtx || "official site" in lowerCtx || "official portal" in lowerCtx
        }?.url
    }

    private fun extractBestImageUrl(imgTag: String): String? {
        val attrs = imgAttrRegex.findAll(imgTag).associate {
            it.groupValues[1].lowercase(Locale.ENGLISH) to it.groupValues[2].trim()
        }
        val ordered = listOfNotNull(
            attrs["data-lazy-src"],
            attrs["data-src"],
            attrs["data-orig-file"],
            attrs["src"]
        )
        return ordered
            .filterNot { it.startsWith("data:", ignoreCase = true) }
            .firstNotNullOfOrNull { UrlValidator.sanitizeUrl(it) }
    }

    private fun extractContentBlocks(html: String): List<ArticleContentBlock> {
        data class PositionedBlock(val start: Int, val end: Int, val block: ArticleContentBlock)

        val candidates = mutableListOf<PositionedBlock>()

        // 1. HTML Tables (2-col KeyValueTable + 3+ col scrollable DataTable)
        tableRegex.findAll(html).forEach { match ->
            val tableBlock = parseHtmlTable(match.groupValues[1])
            if (tableBlock != null) {
                candidates.add(PositionedBlock(match.range.first, match.range.last, tableBlock))
            }
        }

        fun isInsideRange(pos: Int, ranges: List<IntRange>): Boolean = ranges.any { pos in it }
        val tableRanges = candidates.map { it.start..it.end }

        // 2. Gutenberg Figures / Inline Images (skipping figure tables already parsed)
        figureRegex.findAll(html).forEach { match ->
            if (!isInsideRange(match.range.first, tableRanges) && !match.groupValues[1].contains("<table", ignoreCase = true)) {
                val inner = match.groupValues[1]
                val imageUrl = imgTagRegex.find(inner)?.value?.let { extractBestImageUrl(it) }
                if (imageUrl != null) {
                    val caption = figcaptionRegex.find(inner)
                        ?.groupValues?.getOrNull(1)
                        ?.let { stripHtml(it) }
                        ?.takeIf { it.isNotBlank() }
                    val linkUrl = anchorRegex.find(inner)
                        ?.groupValues?.getOrNull(1)
                        ?.let { UrlValidator.sanitizeUrl(it) }
                    candidates.add(
                        PositionedBlock(
                            match.range.first,
                            match.range.last,
                            ArticleContentBlock.InlineImage(imageUrl = imageUrl, caption = caption, linkUrl = linkUrl)
                        )
                    )
                }
            }
        }

        // 3. Blockquotes / Callouts (preserving inline clickable links)
        val occupiedPreQuote = candidates.map { it.start..it.end }
        blockquoteRegex.findAll(html).forEach { match ->
            if (!isInsideRange(match.range.first, occupiedPreQuote)) {
                val rich = parseRichText(match.groupValues[1])
                if (rich.text.isNotBlank()) {
                    candidates.add(
                        PositionedBlock(
                            match.range.first,
                            match.range.last,
                            ArticleContentBlock.CalloutQuote(text = rich.text, links = rich.links)
                        )
                    )
                }
            }
        }

        // 4. Headings
        val occupiedPreHeading = candidates.map { it.start..it.end }
        headingRegex.findAll(html).forEach { match ->
            if (!isInsideRange(match.range.first, occupiedPreHeading)) {
                val level = match.groupValues[1].toIntOrNull() ?: 2
                val text = stripHtml(match.groupValues[2])
                if (text.isNotBlank()) {
                    candidates.add(PositionedBlock(match.range.first, match.range.last, ArticleContentBlock.Heading(text, level)))
                }
            }
        }

        // 5. Ordered & Unordered Lists (preserving inline clickable links inside items)
        val occupiedPreList = candidates.map { it.start..it.end }
        listRegex.findAll(html).forEach { match ->
            if (!isInsideRange(match.range.first, occupiedPreList)) {
                val isOrdered = match.groupValues[1].equals("ol", ignoreCase = true)
                val items = listItemRegex.findAll(match.groupValues[2])
                    .map { parseRichText(it.groupValues[1]) }
                    .filter { it.text.isNotBlank() }
                    .toList()
                if (items.isNotEmpty()) {
                    candidates.add(
                        PositionedBlock(
                            match.range.first,
                            match.range.last,
                            ArticleContentBlock.BulletList(items = items, isOrdered = isOrdered)
                        )
                    )
                }
            }
        }

        // 6. WordPress Gutenberg Button Blocks
        val occupiedPreButton = candidates.map { it.start..it.end }
        wpButtonRegex.findAll(html).forEach { match ->
            if (!isInsideRange(match.range.first, occupiedPreButton)) {
                val rawUrl = match.groupValues[1].ifBlank { match.groupValues[3] }
                val rawLabel = match.groupValues[2].ifBlank { match.groupValues[4] }
                val safeUrl = UrlValidator.sanitizeUrl(rawUrl)
                val label = stripHtml(rawLabel)
                if (safeUrl != null && label.isNotBlank()) {
                    candidates.add(
                        PositionedBlock(
                            match.range.first,
                            match.range.last,
                            ArticleContentBlock.ActionLink(
                                label = label,
                                url = safeUrl,
                                isExternal = UrlValidator.isExternalToNetoday(safeUrl)
                            )
                        )
                    )
                }
            }
        }

        // 7. Paragraphs (preserving inline clickable links + standalone images)
        val occupiedRanges = candidates.map { it.start..it.end }
        paragraphRegex.findAll(html).forEach { match ->
            if (!isInsideRange(match.range.first, occupiedRanges)) {
                val inner = match.groupValues[1]
                val rich = parseRichText(inner)
                val imgUrl = imgTagRegex.find(inner)?.value?.let { extractBestImageUrl(it) }
                val imgLink = if (imgUrl != null) {
                    anchorRegex.find(inner)?.groupValues?.getOrNull(1)?.let { UrlValidator.sanitizeUrl(it) }
                } else null

                if (rich.text.isNotBlank()) {
                    candidates.add(
                        PositionedBlock(
                            match.range.first,
                            match.range.last,
                            ArticleContentBlock.Paragraph(text = rich.text, links = rich.links)
                        )
                    )
                }
                if (imgUrl != null) {
                    candidates.add(
                        PositionedBlock(
                            match.range.last,
                            match.range.last,
                            ArticleContentBlock.InlineImage(imageUrl = imgUrl, caption = null, linkUrl = imgLink)
                        )
                    )
                }
            }
        }

        val sorted = candidates.sortedBy { it.start }.map { it.block }
        if (sorted.isNotEmpty()) return sorted

        val fallbackText = stripHtml(html)
        return if (fallbackText.isNotBlank()) {
            fallbackText.split("\n\n").filter { it.isNotBlank() }.map { ArticleContentBlock.Paragraph(it.trim()) }
        } else {
            emptyList()
        }
    }

    private fun parseHtmlTable(tableInnerHtml: String): ArticleContentBlock? {
        data class RawCell(val isHeaderTag: Boolean, val text: String, val actionUrl: String?)

        val parsedRows = mutableListOf<List<RawCell>>()
        tableRowRegex.findAll(tableInnerHtml).forEach { rowMatch ->
            val cells = tableCellWithTagRegex.findAll(rowMatch.groupValues[1]).map { cellMatch ->
                val isTh = cellMatch.groupValues[1].equals("th", ignoreCase = true)
                val cellHtml = cellMatch.groupValues[2]
                val text = stripHtml(cellHtml)
                val actionUrl = anchorRegex.find(cellHtml)
                    ?.groupValues?.getOrNull(1)
                    ?.let { UrlValidator.sanitizeUrl(it) }
                RawCell(isHeaderTag = isTh, text = text, actionUrl = actionUrl)
            }.toList()
            if (cells.any { it.text.isNotBlank() || it.actionUrl != null }) {
                parsedRows.add(cells)
            }
        }

        if (parsedRows.isEmpty()) return null
        val maxCols = parsedRows.maxOf { it.size }

        if (maxCols >= 3) {
            val firstRow = parsedRows.first()
            val hasExplicitHeader = firstRow.all { it.isHeaderTag } ||
                (parsedRows.size >= 2 && firstRow.none { it.actionUrl != null } && firstRow.all { it.text.length <= 42 })

            val headers = if (hasExplicitHeader) {
                List(maxCols) { idx -> firstRow.getOrNull(idx)?.text.orEmpty() }
            } else {
                emptyList()
            }
            val bodySource = if (hasExplicitHeader) parsedRows.drop(1) else parsedRows
            val dataRows = bodySource.map { row ->
                List(maxCols) { idx ->
                    val cell = row.getOrNull(idx)
                    ArticleTableCell(
                        text = cell?.text.orEmpty(),
                        actionUrl = cell?.actionUrl,
                        isHeader = cell?.isHeaderTag == true
                    )
                }
            }
            return ArticleContentBlock.DataTable(headers = headers, rows = dataRows)
        }

        val kvRows = parsedRows.mapNotNull { cells ->
            val nonEmpty = cells.filter { it.text.isNotBlank() || it.actionUrl != null }
            if (nonEmpty.isEmpty()) return@mapNotNull null
            val rowActionUrl = cells.firstNotNullOfOrNull { it.actionUrl }
            val allTh = cells.size >= 2 && cells.all { it.isHeaderTag } && rowActionUrl == null && parsedRows.size > 1
            when {
                nonEmpty.size >= 2 -> ArticleTableRow(
                    label = nonEmpty[0].text,
                    value = nonEmpty[1].text,
                    actionUrl = rowActionUrl,
                    isHeader = allTh
                )
                else -> ArticleTableRow(
                    label = nonEmpty[0].text,
                    value = "",
                    actionUrl = rowActionUrl,
                    isHeader = nonEmpty[0].isHeaderTag && rowActionUrl == null
                )
            }
        }
        return if (kvRows.isNotEmpty()) ArticleContentBlock.KeyValueTable(kvRows) else null
    }
}
