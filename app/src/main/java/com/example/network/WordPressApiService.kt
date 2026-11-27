package com.example.network

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query

interface WordPressApiService {

    @GET("posts")
    suspend fun getPosts(
        @Query("page") page: Int = 1,
        @Query("per_page") perPage: Int = 15,
        @Query("categories") categoryIds: String? = null,
        @Query("tags") tagIds: String? = null,
        @Query("search") search: String? = null,
        @Query("orderby") orderBy: String = "date",
        @Query("order") order: String = "desc",
        @Query("exclude") exclude: String? = null,
        @Query("after") after: String? = null,
        @Query("status") status: String = "publish",
        @Query("_embed") embed: Int = 1,
        @Header("Cache-Control") cacheControl: String? = null
    ): Response<List<WpPostDto>>

    @GET("posts/{id}")
    suspend fun getPostById(
        @Path("id") id: Long,
        @Query("_embed") embed: Int = 1,
        @Header("Cache-Control") cacheControl: String? = null
    ): Response<WpPostDto>

    @GET("posts")
    suspend fun getPostBySlug(
        @Query("slug") slug: String,
        @Query("_embed") embed: Int = 1,
        @Header("Cache-Control") cacheControl: String? = null
    ): Response<List<WpPostDto>>

    @GET("categories")
    suspend fun getCategories(
        @Query("page") page: Int = 1,
        @Query("per_page") perPage: Int = 100,
        @Query("hide_empty") hideEmpty: Boolean = false,
        @Query("orderby") orderBy: String = "count",
        @Query("order") order: String = "desc",
        @Header("Cache-Control") cacheControl: String? = null
    ): Response<List<WpCategoryDto>>

    @GET("tags")
    suspend fun getTags(
        @Query("page") page: Int = 1,
        @Query("per_page") perPage: Int = 100,
        @Query("hide_empty") hideEmpty: Boolean = false,
        @Query("orderby") orderBy: String = "count",
        @Query("order") order: String = "desc",
        @Header("Cache-Control") cacheControl: String? = null
    ): Response<List<WpTagDto>>

    @GET("media/{id}")
    suspend fun getMediaById(
        @Path("id") mediaId: Long
    ): Response<WpFeaturedMediaDto>

    companion object {
        const val CACHE_CONTROL_NO_CACHE = "no-cache, no-store, max-age=0"
    }
}
