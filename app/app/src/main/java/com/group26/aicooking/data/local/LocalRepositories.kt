package com.group26.aicooking.data.local

import android.content.Context
import com.group26.aicooking.domain.repository.FavoriteRepository
import com.group26.aicooking.domain.repository.UserPreferencesRepository

class LocalRepositories private constructor(
    val favorites: FavoriteRepository,
    val shopping: com.group26.aicooking.domain.repository.ShoppingListRepository,
    val preferences: UserPreferencesRepository,
) {
    companion object {
        fun create(context: Context): LocalRepositories {
            val database = AppDatabase.getInstance(context)
            return LocalRepositories(
                RoomFavoriteRepository(database.favoriteDao()),
                RoomShoppingListRepository(database),
                RoomUserPreferencesRepository(database.userPreferencesDao()),
            )
        }
    }
}
