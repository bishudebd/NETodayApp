package com.example.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class WpRenderedText(
    @SerialName("rendered") val rendered: String? = null,
    @SerialName("protected") val isProtected: Boolean? = null
)

@Serializable
data class WpFeaturedMediaDto(
    @SerialName("id") val id: Long? = null,
    @SerialName("source_url") val sourceUrl: String? = null,
    @SerialName("alt_text") val altText: String? = null,
    @SerialName("media_details") val mediaDetails: JsonElement? = null
) {
    /**
     * Safely extracts the best mobile-friendly image URL from WordPress media_details.sizes,
     * tolerating PHP empty-array serialization (e.g., `"sizes": []` or `"media_details": []`).
     */
    fun bestImageUrl(): String? {
        val detailsObj = mediaDetails as? JsonObject
        val sizesObj = detailsObj?.get("sizes") as? JsonObject
        val preferredOrder = listOf(
            "medium_large",
            "tenweb_optimizer_mobile",
            "large",
            "full",
            "medium"
        )
        for (sizeKey in preferredOrder) {
            val candidate = runCatching {
                sizesObj?.get(sizeKey)?.jsonObject?.get("source_url")?.jsonPrimitive?.contentOrNull
            }.getOrNull()
            if (!candidate.isNullOrBlank()) return candidate
        }
        return sourceUrl?.takeIf { it.isNotBlank() }
    }
}

@Serializable
data class WpOgImageDto(
    @SerialName("url") val url: String? = null
)

@Serializable
data class WpYoastHeadJsonDto(
    @SerialName("og_image") val ogImage: List<WpOgImageDto>? = null
)

@Serializable
data class WpTermDto(
    @SerialName("id") val id: Int? = null,
    @SerialName("name") val name: String? = null,
    @SerialName("slug") val slug: String? = null,
    @SerialName("link") val link: String? = null,
    @SerialName("taxonomy") val taxonomy: String? = null
)

@Serializable
data class WpAuthorDto(
    @SerialName("id") val id: Long? = null,
    @SerialName("name") val name: String? = null,
    @SerialName("slug") val slug: String? = null
)

@Serializable
data class WpEmbeddedDto(
    @SerialName("author") val author: List<WpAuthorDto>? = null,
    @SerialName("wp:featuredmedia") val featuredMedia: List<WpFeaturedMediaDto>? = null,
    @SerialName("wp:term") val terms: List<List<WpTermDto>>? = null
)

@Serializable
data class WpPostDto(
    @SerialName("id") val id: Long,
    @SerialName("date") val date: String? = null,
    @SerialName("date_gmt") val dateGmt: String? = null,
    @SerialName("guid") val guid: WpRenderedText? = null,
    @SerialName("modified") val modified: String? = null,
    @SerialName("modified_gmt") val modifiedGmt: String? = null,
    @SerialName("slug") val slug: String? = null,
    @SerialName("status") val status: String? = null,
    @SerialName("type") val type: String? = null,
    @SerialName("link") val link: String? = null,
    @SerialName("title") val title: WpRenderedText? = null,
    @SerialName("excerpt") val excerpt: WpRenderedText? = null,
    @SerialName("content") val content: WpRenderedText? = null,
    @SerialName("author") val authorId: Long? = null,
    @SerialName("featured_media") val featuredMediaId: Long? = null,
    @SerialName("sticky") val sticky: Boolean? = null,
    @SerialName("categories") val categories: List<Int>? = null,
    @SerialName("tags") val tags: List<Int>? = null,
    @SerialName("jetpack_featured_media_url") val jetpackFeaturedMediaUrl: String? = null,
    @SerialName("yoast_head_json") val yoastHeadJson: WpYoastHeadJsonDto? = null,
    @SerialName("_embedded") val embedded: WpEmbeddedDto? = null
)

@Serializable
data class WpCategoryDto(
    @SerialName("id") val id: Int,
    @SerialName("name") val name: String? = null,
    @SerialName("slug") val slug: String? = null,
    @SerialName("count") val count: Int? = null,
    @SerialName("description") val description: String? = null,
    @SerialName("link") val link: String? = null,
    @SerialName("parent") val parent: Int? = null
)

@Serializable
data class WpTagDto(
    @SerialName("id") val id: Int,
    @SerialName("name") val name: String? = null,
    @SerialName("slug") val slug: String? = null,
    @SerialName("count") val count: Int? = null,
    @SerialName("description") val description: String? = null,
    @SerialName("link") val link: String? = null
)

@Serializable
data class WpApiErrorBody(
    @SerialName("code") val code: String? = null,
    @SerialName("message") val message: String? = null
)
