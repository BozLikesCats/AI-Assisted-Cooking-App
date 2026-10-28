package com.group26.aicooking.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "favorite_recipes")
data class FavoriteEntity(
    @PrimaryKey val recipeId: String,
    val title: String,
    val imageUrl: String? = null,
    val category: String? = null,
    val cuisine: String? = null,
    val savedAtEpochMillis: Long,
    val recipeSnapshotJson: String,
)
