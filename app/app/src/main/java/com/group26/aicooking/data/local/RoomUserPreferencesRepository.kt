package com.group26.aicooking.data.local

import com.group26.aicooking.data.local.dao.UserPreferencesDao
import com.group26.aicooking.data.local.entity.UserPreferencesEntity
import com.group26.aicooking.domain.model.SpecialRequirement
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.domain.repository.UserPreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class RoomUserPreferencesRepository(private val dao: UserPreferencesDao) : UserPreferencesRepository {
    private val json = Json

    override fun observe(): Flow<UserPreferences> = dao.observe().map { it?.toPreferences() ?: UserPreferences() }

    override suspend fun get(): UserPreferences = dao.get()?.toPreferences() ?: UserPreferences()

    override suspend fun save(preferences: UserPreferences) {
        dao.upsert(preferences.toEntity())
    }

    override suspend fun clear() = dao.clear()

    private fun UserPreferences.toEntity() = UserPreferencesEntity(
        time = time.trim().ifEmpty { "Any time" },
        flavorsJson = json.encodeToString(flavors.normalized().sorted()),
        dietsJson = json.encodeToString(diets.normalized().sorted()),
        cuisinesJson = json.encodeToString(cuisines.normalized().sorted()),
        defaultCategory = defaultCategory?.trim()?.takeIf(String::isNotEmpty),
        defaultArea = defaultArea?.trim()?.takeIf(String::isNotEmpty),
        requiredIngredientsJson = json.encodeToString(requiredIngredients.normalized()),
        excludedIngredientsJson = json.encodeToString(excludedIngredients.normalized()),
        specialRequirementsJson = json.encodeToString(specialRequirements.map { it.name }.sorted()),
        difficultiesJson = json.encodeToString(difficulties.normalized().sorted()),
    )

    private fun UserPreferencesEntity.toPreferences() = UserPreferences(
        time = time,
        flavors = json.decodeFromString<List<String>>(flavorsJson).toSet(),
        diets = json.decodeFromString<List<String>>(dietsJson).toSet(),
        cuisines = json.decodeFromString<List<String>>(cuisinesJson).toSet(),
        difficulties = json.decodeFromString<List<String>>(difficultiesJson).toSet(),
        defaultCategory = defaultCategory,
        defaultArea = defaultArea,
        requiredIngredients = json.decodeFromString(requiredIngredientsJson),
        excludedIngredients = json.decodeFromString(excludedIngredientsJson),
        specialRequirements = json.decodeFromString<List<String>>(specialRequirementsJson)
            .mapNotNull { name -> SpecialRequirement.entries.firstOrNull { it.name == name } }.toSet(),
    )

    private fun Iterable<String>.normalized(): List<String> = map(String::trim)
        .filter(String::isNotEmpty).distinct()
}
