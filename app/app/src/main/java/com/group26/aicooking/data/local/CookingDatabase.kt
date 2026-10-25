package com.group26.aicooking.data.local

import android.content.Context
import androidx.room.*
import com.group26.aicooking.ui.prototype.PrototypeRecipe
import com.group26.aicooking.ui.prototype.ReviewedRecipePreview
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Entity(tableName = "preferences")
data class PreferenceRecord(
    @PrimaryKey val id: Int = 1,
    val time: String = "Any time",
    val flavors: Set<String> = emptySet(),
    val diets: Set<String> = emptySet(),
    val cuisines: Set<String> = emptySet(),
)

// One explicitly saved snapshot per recipe; network refreshes never write this table.
@Entity(tableName = "saved_recipes")
data class SavedRecipeRecord(
    @PrimaryKey val recipeId: String,
    val title: String,
    val snapshot: String,
    val savedAt: Long,
)

@Serializable
data class SavedRecipeSnapshot(val source: RecipeSourceInput, val reviewed: ReviewedRecipePreview? = null) {
    fun reviewSource(): PrototypeRecipe = reviewed?.let { snapshot ->
        PrototypeRecipe(snapshot.recipe, snapshot.sourceVersion, snapshot.source, snapshot.rawText,
            snapshot.stepSources.mapNotNull { (id, value) -> value.original?.let { id to it } }.toMap(),
            sourceKey = source.key, preparationId = "saved-${snapshot.previewId}",
            preparationLabel = "Your saved, reviewed steps")
    } ?: source.reviewSource()
}

object LocalSnapshots {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    fun encode(value: SavedRecipeSnapshot): String {
        require(value.source.recipe.id.isNotBlank() && value.source.rawText.isNotBlank())
        require(value.reviewed == null || value.reviewed.recipe.id == value.source.recipe.id)
        return json.encodeToString(value)
    }
    fun decode(value: String): SavedRecipeSnapshot = json.decodeFromString(value)
}

class LocalConverters {
    @TypeConverter fun encodeSet(value: Set<String>): String = Json.encodeToString(value.sorted())
    @TypeConverter fun decodeSet(value: String): Set<String> = Json.decodeFromString<List<String>>(value).toSet()
}

@Dao
interface LocalDataDao {
    @Query("SELECT * FROM preferences WHERE id = 1")
    suspend fun preferences(): PreferenceRecord?
    @Upsert suspend fun savePreferences(value: PreferenceRecord)
    @Query("SELECT * FROM saved_recipes ORDER BY savedAt DESC, recipeId ASC")
    fun savedRecipes(): Flow<List<SavedRecipeRecord>>
    @Upsert suspend fun saveRecipe(value: SavedRecipeRecord)
    @Query("DELETE FROM saved_recipes WHERE recipeId = :recipeId")
    suspend fun removeRecipe(recipeId: String)
}

@Database(entities = [PreferenceRecord::class, SavedRecipeRecord::class], version = 1, exportSchema = true)
@TypeConverters(LocalConverters::class)
abstract class CookingDatabase : RoomDatabase() {
    abstract fun localData(): LocalDataDao

    companion object {
        @Volatile private var instance: CookingDatabase? = null
        fun open(context: Context): CookingDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, CookingDatabase::class.java, "cooking.db")
                // Do not use destructive migration: preferences and saved edits are user data.
                .build().also { instance = it }
        }
    }
}
