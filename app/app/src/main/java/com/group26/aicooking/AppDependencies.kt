package com.group26.aicooking

import android.content.Context
import com.group26.aicooking.account.AccountRuntime
import com.group26.aicooking.ai.*
import com.group26.aicooking.camera.*
import com.group26.aicooking.voice.*
import com.group26.aicooking.data.demo.DemoRecipeDataSource
import com.group26.aicooking.data.demo.InMemoryUserPreferencesRepository
import com.group26.aicooking.data.demo.InMemoryFavoriteRepository
import com.group26.aicooking.data.local.LocalRepositories
import com.group26.aicooking.data.remote.themealdb.CatalogRecipeDataSource
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.domain.repository.UserPreferencesRepository
import com.group26.aicooking.domain.repository.FavoriteRepository
import java.time.LocalTime
import com.group26.aicooking.domain.repository.ShoppingListRepository
import com.group26.aicooking.data.demo.InMemoryShoppingListRepository
import com.group26.aicooking.data.demo.InMemoryPersonalRecipeRepository
import com.group26.aicooking.domain.repository.PersonalRecipeRepository
import com.group26.aicooking.data.demo.InMemoryMealPlanRepository
import com.group26.aicooking.domain.repository.MealPlanRepository
import com.group26.aicooking.domain.repository.BrowseHistoryRepository
import com.group26.aicooking.domain.repository.InMemoryBrowseHistoryRepository
import com.group26.aicooking.domain.repository.SearchPersonalizationRepository
import com.group26.aicooking.domain.repository.InMemorySearchPersonalizationRepository

class AppDependencies(
    val ai: AiGatewayClient,
    val modelSettings: ModelApiSettings,
    val realDevices: Boolean,
    val createVoice: (Context) -> VoiceController,
    val createCamera: (Context) -> CameraCaptureController,
    val recipes: RecipeDataSource,
    val createPreferencesRepository: (Context) -> UserPreferencesRepository,
    val createFavoriteRepository: (Context) -> FavoriteRepository,
    val startupRecommendationEnabled: Boolean = false,
    val localTimeProvider: () -> LocalTime = { LocalTime.now() },
    val createShoppingRepository: (Context) -> ShoppingListRepository = fixedShoppingFactory(),
    val requiresAuthentication: Boolean = false,
    val createPersonalRepository: (Context) -> PersonalRecipeRepository = fixedPersonalFactory(),
    val createAccountRuntime: (Context) -> AccountRuntime = { AccountRuntime.get(it) },
    val bilingualAccountAi: Boolean = realDevices,
    val createWakeWordDetector: (Context) -> WakeWordDetector = { FixedWakeWordDetector() },
    val createMealPlanRepository: (Context) -> MealPlanRepository = fixedMealPlanFactory(),
    val createBrowseHistoryRepository: (Context) -> BrowseHistoryRepository = fixedBrowseHistoryFactory(),
    val createSearchPersonalizationRepository: (Context) -> SearchPersonalizationRepository = fixedSearchPersonalizationFactory(),
) {
    companion object {
        fun production(): AppDependencies {
            val settings = ModelApiSettings()
            return AppDependencies(DirectModelAiClient(settings), settings, true,
                ::AndroidVoiceController, ::AndroidCameraCaptureController, CatalogRecipeDataSource(),
                { context -> LocalRepositories.create(context.applicationContext).preferences },
                { context -> LocalRepositories.create(context.applicationContext).favorites },
                startupRecommendationEnabled = true,
                createShoppingRepository = { context -> LocalRepositories.create(context).shopping }, requiresAuthentication = true,
                createWakeWordDetector = ::SherpaWakeWordDetector)
        }
        fun fixed(recipes: RecipeDataSource = DemoRecipeDataSource(),
            preferences: UserPreferencesRepository = InMemoryUserPreferencesRepository(),
            favorites: FavoriteRepository = InMemoryFavoriteRepository(),
            startupRecommendationEnabled: Boolean = false,
            localTimeProvider: () -> LocalTime = { LocalTime.now() },
            shopping: ShoppingListRepository = InMemoryShoppingListRepository(),
            checklist: suspend (AiRequest) -> PreparationChecklistDraft = { PreparationChecklistDraft(emptyList()) },
            accountRuntime: AccountRuntime? = null, bilingualAccountAi: Boolean = false,
            browseHistory: BrowseHistoryRepository = InMemoryBrowseHistoryRepository(),
            searchPersonalization: SearchPersonalizationRepository = InMemorySearchPersonalizationRepository()) =
            AppDependencies(FixedAiGatewayClient(checklist), ModelApiSettings(), false,
                { FixedVoiceController() }, { FixedCameraCaptureController() }, recipes, { preferences }, { favorites },
                startupRecommendationEnabled, localTimeProvider, { shopping },
                requiresAuthentication = accountRuntime != null, createAccountRuntime = { checkNotNull(accountRuntime) },
                bilingualAccountAi = bilingualAccountAi, createBrowseHistoryRepository = { browseHistory },
                createSearchPersonalizationRepository = { searchPersonalization })
    }
}

object AppDependencyProvider {
    private val production by lazy { AppDependencies.production() }
    private var test: AppDependencies? = null
    private var testRequired = false
    fun installForTests(dependencies: AppDependencies) {
        require(!dependencies.realDevices && dependencies.ai is FixedAiGatewayClient)
        testRequired = true; test = dependencies
    }
    fun clearTests() { test = null /* Fail closed if an instrumented Activity is launched after cleanup. */ }
    fun current(): AppDependencies = if (testRequired) checkNotNull(test) { "Test dependencies were not installed." } else production
}

private fun fixedShoppingFactory(): (Context) -> ShoppingListRepository {
    val repository = InMemoryShoppingListRepository()
    return { repository }
}

private fun fixedPersonalFactory(): (Context) -> PersonalRecipeRepository {
    val repository = InMemoryPersonalRecipeRepository()
    return { repository }
}

private fun fixedMealPlanFactory(): (Context) -> MealPlanRepository {
    val repository = InMemoryMealPlanRepository()
    return { repository }
}

private fun fixedBrowseHistoryFactory(): (Context) -> BrowseHistoryRepository {
    val repository = InMemoryBrowseHistoryRepository()
    return { repository }
}

private fun fixedSearchPersonalizationFactory(): (Context) -> SearchPersonalizationRepository {
    val repository = InMemorySearchPersonalizationRepository()
    return { repository }
}
