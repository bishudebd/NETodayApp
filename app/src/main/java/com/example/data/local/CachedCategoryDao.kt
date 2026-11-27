package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CachedCategoryDao {

    @Query("SELECT * FROM cached_categories ORDER BY count DESC")
    fun observeCategories(): Flow<List<CachedCategoryEntity>>

    @Query("SELECT * FROM cached_categories ORDER BY count DESC")
    suspend fun getCategoriesSnapshot(): List<CachedCategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategories(entities: List<CachedCategoryEntity>)

    @Query("DELETE FROM cached_categories")
    suspend fun clearAll()
}
