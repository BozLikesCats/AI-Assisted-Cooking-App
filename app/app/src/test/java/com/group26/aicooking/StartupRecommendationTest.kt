package com.group26.aicooking

import androidx.lifecycle.ViewModelStore
import com.group26.aicooking.data.remote.themealdb.CatalogRecipeDataSource
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.domain.repository.RecipeDataSource
import com.group26.aicooking.ui.startup.*
import java.io.IOException
import java.time.LocalTime
import kotlin.random.Random
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StartupRecommendationTest {
    @get:Rule val main = MainDispatcherRule()
    private val breakfast = Recipe("breakfast", "Egg toast", category = "Breakfast")
    private val tagged = Recipe("tagged", "Pancakes", category = "Dessert", tags = listOf("Breakfast"))
    private val dessert = Recipe("dessert", "Chocolate cake", category = "Dessert")
    private val regular = Recipe("regular", "Tomato soup", category = "Vegetarian")

    private class Source(var recipes: List<Recipe>) : RecipeDataSource {
        val queries = mutableListOf<Pair<String, String>>()
        var failure = false
        var gate: CompletableDeferred<Unit>? = null
        override suspend fun getRecipes(query: String, category: String): List<Recipe> {
            queries += query to category
            gate?.let { withContext(NonCancellable) { it.await() } }
            if (failure) throw IOException("Catalogue unavailable")
            return recipes
        }
    }

    @Test fun exactLocalTimeBoundariesSelectOnlyTheCorrectPool() {
        val recipes = listOf(breakfast, tagged, dessert, regular)
        val cases = mapOf("00:00" to StartupRecommendationKind.DESSERT,
            "05:59:59.999999999" to StartupRecommendationKind.DESSERT,
            "06:00" to StartupRecommendationKind.BREAKFAST,
            "09:59:59.999999999" to StartupRecommendationKind.BREAKFAST,
            "10:00" to StartupRecommendationKind.GENERAL,
            "14:59:59.999999999" to StartupRecommendationKind.GENERAL,
            "15:00" to StartupRecommendationKind.DESSERT,
            "16:59:59.999999999" to StartupRecommendationKind.DESSERT,
            "17:00" to StartupRecommendationKind.GENERAL,
            "20:59:59.999999999" to StartupRecommendationKind.GENERAL,
            "21:00" to StartupRecommendationKind.DESSERT,
            "23:59:59.999999999" to StartupRecommendationKind.DESSERT)
        for ((text, expectedKind) in cases) {
            val time = LocalTime.parse(text)
            assertEquals(text, expectedKind, startupRecommendationKind(time))
            repeat(20) { seed ->
                val selected = selectStartupRecipe(recipes, time, Random(seed))!!
                assertTrue(text, when (expectedKind) {
                    StartupRecommendationKind.BREAKFAST -> selected.isBreakfast()
                    StartupRecommendationKind.DESSERT -> selected.isDessert()
                    StartupRecommendationKind.GENERAL -> !selected.isBreakfast()
                })
            }
        }
    }

    @Test fun dessertUsesItsCategoryOrSourceTagsWithoutTreatingSweetFoodAsDessert() {
        assertTrue(dessert.isDessert())
        assertTrue(regular.copy(category = " dEsSeRt ").isDessert())
        assertTrue(regular.copy(tags = listOf(" Dessert ")).isDessert())
        assertTrue(regular.copy(tags = listOf("Fish", " dEsErT ")).isDessert())
        assertFalse(regular.copy(title = "Sweet dessert-style soup", tags = listOf("Sweet", "DessertFood")).isDessert())
        for (time in listOf(LocalTime.of(15, 0), LocalTime.of(21, 0), LocalTime.MIDNIGHT)) {
            assertEquals(tagged, selectStartupRecipe(listOf(tagged, breakfast, regular), time))
            assertNull(selectStartupRecipe(listOf(breakfast, regular), time))
        }
        // The unchanged general pool still allows desserts, but excludes breakfast/dessert overlaps.
        for (time in listOf(LocalTime.of(10, 0), LocalTime.of(17, 0), LocalTime.of(20, 59))) {
            assertEquals(dessert, selectStartupRecipe(listOf(dessert), time))
            assertNull(selectStartupRecipe(listOf(tagged), time))
        }
    }

    @Test fun categoryOrExactTagDefinesBreakfastWithoutInferringFromTitleOrBrunch() {
        assertTrue(breakfast.isBreakfast())
        assertTrue(tagged.isBreakfast())
        assertTrue(regular.copy(category = " bReAkFaSt ").isBreakfast())
        assertTrue(regular.copy(tags = listOf("Fish", " BREAKFAST ")).isBreakfast())
        assertFalse(regular.copy(title = "Breakfast soup", tags = listOf("Brunch", "BreakfastFood")).isBreakfast())
        assertFalse(regular.isBreakfast())
    }

    @Test fun duplicatesDoNotWeightTheRandomSelectionAndEmptyPoolsNeverCrossPeriods() {
        val unique = listOf(breakfast, tagged)
        val duplicates = List(100) { breakfast } + tagged
        val selected = mutableSetOf<String>()
        repeat(50) { seed ->
            val actual = selectStartupRecipe(duplicates, LocalTime.of(8, 0), Random(seed))!!
            assertEquals(unique.random(Random(seed)).id, actual.id)
            selected += actual.id
        }
        assertEquals(setOf(breakfast.id, tagged.id), selected)
        assertNull(selectStartupRecipe(emptyList(), LocalTime.NOON))
        assertNull(selectStartupRecipe(listOf(regular), LocalTime.of(8, 0)))
        assertNull(selectStartupRecipe(listOf(breakfast), LocalTime.NOON))
    }

    @Test fun loadingUsesOneFrozenLaunchTimeAndTheFullUnfilteredSourceOnlyOnce() = runTest {
        val source = Source(listOf(breakfast, regular)).apply { gate = CompletableDeferred() }
        var time = LocalTime.of(9, 59)
        var clockReads = 0
        val vm = StartupRecommendationViewModel(source, now = { clockReads++; time })
        time = LocalTime.of(10, 1)
        vm.load(); vm.load()
        runCurrent()
        assertEquals(StartupRecommendationStatus.LOADING, vm.state.value.status)
        assertEquals(listOf("" to "All"), source.queries)
        source.gate!!.complete(Unit)
        runCurrent()
        assertEquals(breakfast, vm.state.value.recipe)
        assertEquals(breakfast, vm.dismiss())
        assertNull(vm.dismiss())
        vm.load()
        assertEquals(1, clockReads)
        assertEquals(1, source.queries.size)
        assertEquals(StartupRecommendationStatus.FINISHED, vm.state.value.status)
        val nextLaunch = StartupRecommendationViewModel(source, now = { time })
        nextLaunch.load(); runCurrent()
        assertEquals(regular, nextLaunch.state.value.recipe)
    }

    @Test fun disabledEmptyAndFailedLoadsFinishWithoutAutomaticRetries() = runTest {
        val disabledSource = Source(listOf(regular))
        val disabled = StartupRecommendationViewModel(disabledSource, enabled = false)
        disabled.load(); runCurrent()
        assertTrue(disabledSource.queries.isEmpty())
        for (source in listOf(Source(emptyList()), Source(listOf(regular)).apply { failure = true })) {
            val vm = StartupRecommendationViewModel(source, now = { LocalTime.NOON })
            vm.load(); runCurrent(); vm.load()
            assertEquals(StartupRecommendationStatus.FINISHED, vm.state.value.status)
            assertNull(vm.state.value.recipe)
            assertEquals(1, source.queries.size)
        }
    }

    @Test fun aDessertLaunchStaysFrozenAcrossSixAndANewLaunchUsesBreakfast() = runTest {
        val source = Source(listOf(breakfast, dessert)).apply { gate = CompletableDeferred() }
        var time = LocalTime.of(5, 59)
        val vm = StartupRecommendationViewModel(source, now = { time })
        time = LocalTime.of(6, 1)
        vm.load(); runCurrent()
        source.gate!!.complete(Unit); runCurrent()
        assertEquals(StartupRecommendationKind.DESSERT, vm.state.value.kind)
        assertEquals(dessert, vm.state.value.recipe)
        val next = StartupRecommendationViewModel(source, now = { time })
        next.load(); runCurrent()
        assertEquals(StartupRecommendationKind.BREAKFAST, next.state.value.kind)
        assertEquals(breakfast, next.state.value.recipe)
    }

    @Test fun dismissOrClearingTheOwnerCannotPublishALateRecommendation() = runTest {
        for (clearOwner in listOf(false, true)) {
            val source = Source(listOf(regular)).apply { gate = CompletableDeferred() }
            val vm = StartupRecommendationViewModel(source, now = { LocalTime.NOON })
            val store = ViewModelStore().apply { put("startup", vm) }
            vm.load(); runCurrent()
            if (clearOwner) store.clear() else vm.dismiss()
            source.gate!!.complete(Unit); runCurrent()
            assertNull(vm.state.value.recipe)
            assertNotEquals(StartupRecommendationStatus.READY, vm.state.value.status)
            store.clear()
        }
    }

    @Test fun productionEnablesRecommendationsAndFixedDependenciesOptInWithAFixedClock() {
        assertTrue(AppDependencies.production().startupRecommendationEnabled)
        assertFalse(AppDependencies.fixed().startupRecommendationEnabled)
        val dependencies = AppDependencies.fixed(startupRecommendationEnabled = true,
            localTimeProvider = { LocalTime.of(7, 30) })
        assertTrue(dependencies.startupRecommendationEnabled)
        assertEquals(LocalTime.of(7, 30), dependencies.localTimeProvider())
    }

    @Test fun bundledCataloguePartitionsIntoBreakfastAndNonBreakfastWithoutChangingTheData() = runTest {
        val recipes = CatalogRecipeDataSource().getRecipes()
        assertEquals(793, recipes.size)
        assertEquals(28, recipes.count { it.isBreakfast() })
        assertEquals(765, recipes.count { !it.isBreakfast() })
        assertEquals(168, recipes.count { it.isDessert() })
        assertEquals(4, recipes.count { it.isDessert() && it.isBreakfast() })
    }
}
