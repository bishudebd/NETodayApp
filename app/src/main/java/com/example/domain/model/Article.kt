package com.example.domain.model

data class Article(
    val id: Long,
    val title: String,
    val excerpt: String,
    val contentHtml: String,
    val link: String,
    val featuredImageUrl: String?,
    val publishedDate: String,
    val modifiedDate: String,
    val categoryIds: List<Int>,
    val categoryName: String,
    val categorySlug: String,
    val authorName: String = "NEToday Desk",
    val isBookmarked: Boolean = false
)

data class ArticleInlineLink(
    val label: String,
    val url: String,
    val start: Int,
    val end: Int
)

data class ArticleRichText(
    val text: String,
    val links: List<ArticleInlineLink> = emptyList()
)

data class ArticleTableRow(
    val label: String,
    val value: String,
    val actionUrl: String? = null,
    val isHeader: Boolean = false
)

data class ArticleTableCell(
    val text: String,
    val actionUrl: String? = null,
    val isHeader: Boolean = false
)

sealed interface ArticleContentBlock {
    data class Heading(val text: String, val level: Int = 2) : ArticleContentBlock
    data class Paragraph(
        val text: String,
        val links: List<ArticleInlineLink> = emptyList()
    ) : ArticleContentBlock
    data class BulletList(
        val items: List<ArticleRichText>,
        val isOrdered: Boolean = false
    ) : ArticleContentBlock
    data class KeyValueTable(val rows: List<ArticleTableRow>) : ArticleContentBlock
    data class DataTable(
        val headers: List<String>,
        val rows: List<List<ArticleTableCell>>
    ) : ArticleContentBlock
    data class InlineImage(
        val imageUrl: String,
        val caption: String? = null,
        val linkUrl: String? = null
    ) : ArticleContentBlock
    data class CalloutQuote(
        val text: String,
        val links: List<ArticleInlineLink> = emptyList()
    ) : ArticleContentBlock
    data class ActionLink(
        val label: String,
        val url: String,
        val isExternal: Boolean = true
    ) : ArticleContentBlock
}

data class JobDetailSections(
    val importantDates: List<String> = emptyList(),
    val vacancyDetails: List<String> = emptyList(),
    val eligibility: List<String> = emptyList(),
    val ageLimit: List<String> = emptyList(),
    val applicationFee: List<String> = emptyList(),
    val selectionProcess: List<String> = emptyList(),
    val howToApply: List<String> = emptyList(),
    val officialNotificationUrl: String? = null,
    val applyOnlineUrl: String? = null,
    val officialWebsiteUrl: String? = null,
    val contentBlocks: List<ArticleContentBlock> = emptyList()
) {
    val hasStructuredHighlights: Boolean
        get() = importantDates.isNotEmpty() ||
            vacancyDetails.isNotEmpty() ||
            eligibility.isNotEmpty() ||
            ageLimit.isNotEmpty() ||
            applicationFee.isNotEmpty() ||
            selectionProcess.isNotEmpty() ||
            howToApply.isNotEmpty()
}
