package com.group26.aicooking.data.local.entity

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.PrimaryKey

@Entity(tableName = "user_preferences")
data class UserPreferencesEntity(
    @PrimaryKey val id: Int = 1,
    val time: String,
    val flavorsJson: String,
    val dietsJson: String,
    val cuisinesJson: String,
    val defaultCategory: String?,
    val defaultArea: String?,
    val requiredIngredientsJson: String,
    val excludedIngredientsJson: String,
    val specialRequirementsJson: String,
    @ColumnInfo(defaultValue = "'[]'") val difficultiesJson: String = "[]",
)
