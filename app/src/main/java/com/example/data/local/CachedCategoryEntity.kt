package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.network.WpCategoryDto

@Entity(tableName = "cached_categories")
data class CachedCategoryEntity(
    @PrimaryKey val id: Int,
    val name: String,
    val slug: String,
    val count: Int,
    val description: String,
    val parentId: Int,
    val cachedAt: Long = System.currentTimeMillis()
) {
    fun toDto(): WpCategoryDto = WpCategoryDto(
        id = id,
        name = name,
        slug = slug,
        count = count,
        description = description,
        parent = parentId
    )

    companion object {
        fun fromDto(dto: WpCategoryDto): CachedCategoryEntity = CachedCategoryEntity(
            id = dto.id,
            name = dto.name.orEmpty(),
            slug = dto.slug.orEmpty(),
            count = dto.count ?: 0,
            description = dto.description.orEmpty(),
            parentId = dto.parent ?: 0,
            cachedAt = System.currentTimeMillis()
        )
    }
}
