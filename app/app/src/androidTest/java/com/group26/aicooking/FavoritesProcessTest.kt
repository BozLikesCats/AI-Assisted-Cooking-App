package com.group26.aicooking

import android.graphics.Bitmap
import android.os.Process
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.group26.aicooking.data.local.AppDatabase
import com.group26.aicooking.data.local.RoomFavoriteRepository
import com.group26.aicooking.ui.recipe.RecipeSourceInput
import com.group26.aicooking.ui.saved.FavoritesViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import java.io.File

/** Run save and reopen in separate instrumentations, with an adb force-stop in between. */
class FavoritesProcessTest {
    private val arguments = InstrumentationRegistry.getArguments()
    private val phase = arguments.getString("favoriteProbePhase")
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val source = FavoriteUiSource()
    private lateinit var db: AppDatabase
    private lateinit var repository: RoomFavoriteRepository
    private val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        private lateinit var previous: AppDependencies
        override fun before() {
            assumeTrue(phase == "save" || phase == "reopen")
            previous = AppDependencyProvider.current()
            if (phase == "save") context.deleteDatabase("favorites-process-test.db")
            db = Room.databaseBuilder(context, AppDatabase::class.java, "favorites-process-test.db").build()
            repository = RoomFavoriteRepository(db.favoriteDao())
            if (phase == "reopen") {
                source.recipes = source.recipes.map { it.copy(title = "Changed catalogue recipe", rawInstructions = "Different text.") }
                source.failDetails = true
            }
            AppDependencyProvider.installForTests(AppDependencies.fixed(source, favorites = repository))
        }
        override fun after() { AppDependencyProvider.installForTests(previous); db.close() }
    }).around(compose)

    @Test fun savedRecipeSurvivesProcessRestart() {
        val id = favoriteUiRecipe().id
        val processFile = File(context.filesDir, "favorites-test-process.txt")
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("nav-saved").fetchSemanticsNodes().isNotEmpty() }
        val vm = ViewModelProvider(compose.activity)[FavoritesViewModel::class.java]
        if (phase == "save") {
            compose.scrollToNode("recipes-screen", hasTestTag("recipe-card-$id"))
            compose.onNodeWithTag("recipe-card-$id").openRecipeDetails()
            compose.onNodeWithTag("favorite-$id").performClick()
            compose.waitUntil(5_000) { vm.state.value.isFavorite(id) }
            val saved = runBlocking { repository.getById(id)!! }
            assertEquals(RecipeSourceInput.fromRecipe(favoriteUiRecipe()).metadata(), saved.source)
            processFile.writeText(Process.myPid().toString())
            println("FAVORITES_PROCESS_SAVED pid=${Process.myPid()} timestamp=${saved.savedAtEpochMillis}")
        } else {
            val oldPid = processFile.readText().toInt()
            assertNotEquals(oldPid, Process.myPid())
            val calls = source.detailCalls
            compose.onNodeWithTag("nav-saved").performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithTag("recipe-card-$id").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag("recipe-card-$id").assertIsDisplayed()
            capture("saved")
            compose.onNodeWithTag("recipe-card-$id").openRecipeDetails()
            compose.onNodeWithTag("favorite-$id").assertIsOn()
            compose.onNodeWithTag("start-cooking").assertIsDisplayed()
            assertEquals(favoriteUiRecipe().rawInstructions, vm.detail.value.source!!.rawText)
            assertEquals("Tomato soup", vm.detail.value.source!!.recipe.title)
            assertEquals(calls, source.detailCalls)
            capture("detail")
            compose.onNodeWithTag("start-cooking").performClick()
            compose.onNodeWithTag("confirm-review").performClick()
            compose.onNodeWithTag("complete-step").assertIsDisplayed()
            println("FAVORITES_PROCESS_REOPENED oldPid=$oldPid newPid=${Process.myPid()} detailCalls=${source.detailCalls - calls}")
        }
    }

    private fun capture(page: String) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        // Let the window compositor present the ready page after Room loading/navigation.
        android.os.SystemClock.sleep(500)
        val screenshot = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        val label = arguments.getString("layoutLabel") ?: "phone"
        val output = File(context.getExternalFilesDir(null), "favorites-$label-$page.png")
        output.outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        screenshot.recycle()
    }
}
