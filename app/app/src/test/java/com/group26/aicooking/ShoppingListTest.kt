package com.group26.aicooking

import androidx.lifecycle.ViewModelStore
import com.group26.aicooking.ai.FixedAiGatewayClient
import com.group26.aicooking.data.demo.InMemoryShoppingListRepository
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.*
import com.group26.aicooking.ui.shopping.*
import com.group26.aicooking.ui.whatcanicook.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShoppingListTest {
    @get:Rule val main = MainDispatcherRule()
    private val soup = Recipe("soup", "Soup", ingredients = listOf(Ingredient(" Onion ", "1"),
        Ingredient("onion", "2 tbsp"), Ingredient("Red onion", "1"), Ingredient("Milk", ""), Ingredient(" ", "3")))
    private fun apply(items: List<ShoppingItem>, change: ShoppingChange) = changeShoppingList(items, change, 100)
    private fun added(recipe: Recipe = soup) = apply(emptyList(), ShoppingChange.Add(shoppingEntries(recipe)))

    @Test fun selectionRetainsRawAmountsAndDuplicateRowsAndStableIdentity() {
        val all = shoppingEntries(soup)
        val missing = shoppingEntries(soup, listOf(" ONION "))
        assertEquals(listOf("1", "2 tbsp"), missing.map { it.amount })
        assertEquals(all.take(2).map { it.id }, missing.map { it.id })
        assertEquals(4, all.size)
        assertTrue(shoppingEntries(soup, emptyList()).isEmpty())
        assertTrue(shoppingEntries(soup.copy(ingredients = emptyList())).isEmpty())
    }

    @Test fun groupsOnlyNormalizeWhitespaceAndCaseAndPreserveInsertionOrder() {
        val items = added()
        assertEquals(listOf("onion", "red onion", "milk"), items.map { it.key })
        assertEquals(listOf("1", "2 tbsp"), items.first().entries.map { it.amount })
        assertEquals("Amount not specified", items.last().entries.single().amountLabel)
        val next = apply(items, ShoppingChange.Add(listOf(manualShoppingEntry("  ONION ", "1 bag"), manualShoppingEntry("onions", "2"))))
        assertEquals(3, next.first().entries.size)
        assertEquals("onions", next.last().key)
    }

    @Test fun repeatedGenerationPreservesEditsAndPurchasedAndFullAddOnlyFillsGaps() {
        var items = apply(emptyList(), ShoppingChange.Add(shoppingEntries(soup, listOf("onion"))))
        val id = items.first().entries.first().id
        items = apply(items, ShoppingChange.Edit(id, "Shallot", "3"))
        items = apply(items, ShoppingChange.Purchased("shallot", true))
        items = apply(items, ShoppingChange.Add(shoppingEntries(soup)))
        val entry = items.flatMap { it.entries }.single { it.id == id }
        assertEquals("Shallot", entry.name)
        assertEquals("Onion", entry.originalName)
        assertEquals("1", entry.originalAmount)
        assertTrue(items.single { it.key == "shallot" }.purchased)
        assertEquals(4, items.sumOf { it.entries.size })
        assertEquals(items, apply(items, ShoppingChange.Add(shoppingEntries(soup))))
    }

    @Test fun newRequirementAndRealEditReopenPurchasedGroupButNoOpDoesNot() {
        var items = apply(added(), ShoppingChange.Purchased("onion", true))
        val entry = items.first().entries.first()
        assertEquals(items, apply(items, ShoppingChange.Edit(entry.id, entry.name, entry.amount)))
        items = apply(items, ShoppingChange.Edit(entry.id, entry.name, "9"))
        assertFalse(items.first().purchased)
        items = apply(items, ShoppingChange.Purchased("onion", true))
        items = apply(items, ShoppingChange.Add(shoppingEntries(soup.copy(id = "curry", title = "Curry"))))
        assertFalse(items.first().purchased)
        assertEquals(4, items.first().entries.size)
    }

    @Test fun preparationReaddRefreshesSelectedRecipeAmountsAndKeepsShoppingEdits() = runTest {
        val personal = Recipe("personal-soup", "My soup", ingredients = listOf(
            Ingredient("Onion", "100 g", "onion"), Ingredient("Garlic", "100 g", "garlic"),
            Ingredient("Rice", "100 g", "rice")))
        val (onion, garlic, rice) = shoppingEntries(personal)
        val repository = InMemoryShoppingListRepository()
        repository.change(ShoppingChange.Add(listOf(onion, garlic, rice)))
        repository.change(ShoppingChange.Edit(onion.id, "Yellow onion", "100 g"))
        repository.change(ShoppingChange.Edit(garlic.id, "Minced garlic", "150 g"))
        repository.change(ShoppingChange.Purchased("yellow onion", true))
        val before = repository.observe().first()
        val revised = personal.copy(ingredients = personal.ingredients.map { it.copy(amount = "200 g") })
        val selected = shoppingEntries(revised, ingredientIndices = setOf(0, 1))
        assertTrue(selected.all { shoppingItemFor(it, before) == null })

        val vm = ShoppingListViewModel(repository)
        val store = ViewModelStore().apply { put("shopping", vm) }
        try {
            runCurrent()
            vm.addMissing(selected)
            assertNotNull(vm.state.value.replacement)
            assertEquals(before, repository.observe().first())
            vm.confirmReplacement()
            runCurrent()

            val after = repository.observe().first()
            val entries = after.flatMap { it.entries }
            assertEquals(3, entries.size)
            val updatedOnion = entries.single { it.id == onion.id }
            assertEquals("Yellow onion", updatedOnion.name)
            assertEquals("200 g", updatedOnion.amount)
            assertEquals("200 g", updatedOnion.originalAmount)
            assertFalse(after.single { it.key == updatedOnion.key }.purchased)
            val editedGarlic = entries.single { it.id == garlic.id }
            assertEquals("Minced garlic", editedGarlic.name)
            assertEquals("150 g", editedGarlic.amount)
            assertEquals("200 g", editedGarlic.originalAmount)
            assertEquals(before.single { it.key == rice.key }, after.single { it.key == rice.key })
            assertTrue(selected.all { shoppingItemFor(it, after) != null })
        } finally { store.clear() }
    }

    @Test fun movingEntryKeepsOldGroupStateAndClearsEmptyGroups() {
        var items = apply(added(), ShoppingChange.Purchased("onion", true))
        items = apply(items, ShoppingChange.Purchased("milk", true))
        items = apply(items, ShoppingChange.Edit(items.first().entries.first().id, "Milk", "2"))
        assertTrue(items.single { it.key == "onion" }.purchased)
        assertFalse(items.single { it.key == "milk" }.purchased)
        items = apply(items, ShoppingChange.DeleteEntry(items.single { it.key == "onion" }.entries.single().id))
        assertFalse(items.any { it.key == "onion" })
        try { apply(items, ShoppingChange.Edit("deleted", "Milk", "1")); fail() } catch (_: IllegalStateException) { }
    }

    @Test fun clearShareAndReaddHaveNoHiddenHistory() {
        var items = apply(added(), ShoppingChange.Purchased("onion", true))
        val share = shoppingShareText(items)
        assertFalse(share.contains("Soup — 2 tbsp"))
        assertTrue(share.contains("Amount not specified"))
        items = apply(items, ShoppingChange.ClearPurchased)
        assertEquals(2, items.size)
        items = apply(items, ShoppingChange.Add(shoppingEntries(soup)))
        assertEquals(3, items.size)
        items = apply(items, ShoppingChange.DeleteGroup("milk"))
        assertEquals(2, items.size)
        assertEquals("", shoppingShareText(apply(items, ShoppingChange.ClearAll)))
    }

    @Test fun sectionsSeparateRecipesAndOnlyShareIngredientsFromDistinctRecipeIds() {
        var items = added()
        assertEquals(listOf("recipe:soup"), shoppingSections(items).map { it.id })
        // A second recipe with the same title is still a separate source.
        val curry = Recipe("curry", "Soup", ingredients = listOf(Ingredient(" ONION ", "2"), Ingredient("Rice", "200g")))
        items = apply(items, ShoppingChange.Add(shoppingEntries(curry)))
        items = apply(items, ShoppingChange.Add(listOf(manualShoppingEntry("Soap", "1 bar"), manualShoppingEntry("Rice", "100g"))))
        val sections = shoppingSections(items)
        assertEquals(listOf("shared", "recipe:soup", "recipe:curry", "manual"), sections.map { it.id })
        assertEquals(listOf("onion"), sections[0].items.map { it.key })
        assertEquals(listOf("red onion", "milk"), sections[1].items.map { it.key })
        assertEquals(listOf("rice"), sections[2].items.map { it.key })
        assertEquals("300 g", sections[2].items.single().amountSummary)
        assertEquals(listOf("soap"), sections[3].items.map { it.key })
        assertEquals(items.map { it.key }.toSet(), sections.flatMap { it.items }.map { it.key }.toSet())
        assertEquals(items.size, sections.sumOf { it.items.size })
    }

    @Test fun amountsSumDecimalsFractionsAliasesAndCompatibleMetricUnitsExactly() {
        val examples = listOf(
            listOf("200g", "300 grams", "0.5 KG") to "1000 g",
            listOf("250ml", "1 litre") to "1250 ml",
            listOf("1", "2", "0.5") to "3.5",
            listOf("0.1 tsp", "0.2 teaspoons") to "0.3 tsp",
            listOf("1/3 cup", "2/3 Cups") to "1 cup",
            listOf("1/3 cup", "1 cup") to "1 1/3 cup",
            listOf("1 1/2 tbs", "½ tablespoon", "1-¼ tbsp.") to "3.25 tbsp",
            listOf("2½ tsp", "1 / 2 tsp") to "3 tsp",
            listOf(".5 lb", "1/2 pounds") to "1 lb",
            listOf("1 clove", "2 cloves") to "3 clove"
        )
        examples.forEach { (input, expected) -> assertEquals(input.toString(), expected, shoppingAmountSummary(input)) }
    }

    @Test fun uncertainAmountsAndIncompatibleUnitsRemainVisibleWithoutInventedConversions() {
        assertEquals("500 g + 1 cup + 2; To taste; Amount not specified",
            shoppingAmountSummary(listOf("200g", "300g", "1 cup", "2", "To taste", "")))
        assertEquals("1 tbsp + 2 tsp", shoppingAmountSummary(listOf("1 tbsp", "2 tsp")))
        listOf("1/0 tsp", "1-2 cups", "1,5 kg", "-2 g", "1e3 g", "200g chopped", "25g/1oz", "2 x 400g cans", "1 can")
            .forEach { raw -> assertEquals("1 g; $raw", shoppingAmountSummary(listOf(raw, "1 g"))) }
        assertEquals("Amount not specified; Amount not specified", shoppingAmountSummary(listOf("", " ")))
        assertEquals("200g chopped", shoppingAmountSummary(listOf("200g chopped")))
    }

    @Test fun sharedTotalsRecalculateFromEditsAndMoveBackToRecipeAfterRemoval() {
        val first = Recipe("a", "Curry", ingredients = listOf(Ingredient("Rice", "200g")))
        val second = Recipe("b", "Soup", ingredients = listOf(Ingredient("Rice", "100g")))
        val third = Recipe("c", "Salad", ingredients = listOf(Ingredient("Rice", "50g")))
        var items = apply(added(first), ShoppingChange.Add(shoppingEntries(second) + shoppingEntries(third)))
        assertEquals("350 g", items.single().amountSummary)
        assertEquals("shared", shoppingSections(items).single().id)
        val secondId = shoppingEntries(second).single().id
        items = apply(items, ShoppingChange.Edit(secondId, "Rice", "0.5kg"))
        assertEquals("750 g", items.single().amountSummary)
        assertEquals("100g", items.single().entries.single { it.id == secondId }.originalAmount)
        items = apply(items, ShoppingChange.Edit(secondId, "Brown rice", "0.5kg"))
        assertEquals("250 g", items.single { it.key == "rice" }.amountSummary)
        items = apply(items, ShoppingChange.DeleteEntry(shoppingEntries(third).single().id))
        assertEquals(listOf("recipe:a", "recipe:b"), shoppingSections(items).map { it.id })
        assertEquals("200g", items.single { it.key == "rice" }.amountSummary)
    }

    @Test fun shareUsesTheSameSectionsTotalsAndOriginalSourceAmountsForPendingItems() {
        val first = Recipe("a", "Curry", ingredients = listOf(Ingredient("Rice", "200g"), Ingredient("Chicken", "1")))
        val second = Recipe("b", "Soup", ingredients = listOf(Ingredient("Rice", "300g"), Ingredient("Carrot", "2")))
        var items = apply(added(first), ShoppingChange.Add(shoppingEntries(second)))
        val share = shoppingShareText(items)
        assertTrue(share.startsWith("Shopping list\n\nShared ingredients\nRice — 500 g\n  Curry — 200g\n  Soup — 300g"))
        assertTrue(share.contains("\n\nCurry\nChicken — 1"))
        assertTrue(share.contains("\n\nSoup\nCarrot — 2"))
        items = apply(items, ShoppingChange.Purchased("rice", true))
        assertFalse(shoppingShareText(items).contains("Shared ingredients"))
        assertFalse(shoppingShareText(items).contains("Rice"))
    }

    @Test fun ingredientsEntryUsesCurrentMatchedSnapshotAndRejectsStaleResults() = runTest {
        val source = object : RecipeDataSource {
            override suspend fun getRecipes(query: String, category: String) = listOf(soup)
            override suspend fun findByIngredient(ingredient: String) = listOf(RecipePreview(soup.id, soup.title))
        }
        val vm = IngredientsViewModel(FixedAiGatewayClient(), source)
        val store = ViewModelStore().apply { put("ingredients", vm) }
        try {
            vm.onEvent(IngredientsEvent.AddSuggestion("onion")); vm.onEvent(IngredientsEvent.Find); advanceUntilIdle()
            assertEquals(listOf("milk"), vm.shoppingEntriesFor("soup")!!.map { it.key })
            vm.onEvent(IngredientsEvent.AddSuggestion("milk"))
            assertNull(vm.shoppingEntriesFor("soup"))
        } finally { store.clear() }
    }

    @Test fun failureRetryIsFrozenAndDoubleClickOnlyWritesOnce() = runTest {
        val backing = InMemoryShoppingListRepository()
        var fail = true
        var calls = 0
        val gate = CompletableDeferred<Unit>()
        val repo = object : ShoppingListRepository {
            override fun observe() = backing.observe()
            override suspend fun change(change: ShoppingChange): Int {
                calls++; gate.await(); if (fail) error("disk unavailable")
                return backing.change(change)
            }
        }
        val vm = ShoppingListViewModel(repo)
        val store = ViewModelStore().apply { put("shopping", vm) }
        try {
            runCurrent(); vm.add(shoppingEntries(soup)); vm.add(shoppingEntries(soup)); runCurrent()
            assertEquals(1, calls); assertTrue(vm.state.value.busy)
            gate.complete(Unit); runCurrent()
            assertEquals("Retry", vm.state.value.message!!.action)
            assertTrue(backing.observe().first().isEmpty())
            fail = false; vm.retryMessage(vm.state.value.message!!.id); runCurrent()
            assertEquals(4, backing.observe().first().sumOf { it.entries.size })
            assertFalse(vm.state.value.busy)
        } finally { store.clear() }
    }

    @Test fun editorValidatesRetainsFailureAndCanSaveAfterRecovery() = runTest {
        val backing = InMemoryShoppingListRepository()
        var fail = true
        val repo = object : ShoppingListRepository {
            override fun observe() = backing.observe()
            override suspend fun change(change: ShoppingChange): Int { if (fail) error("disk"); return backing.change(change) }
        }
        val vm = ShoppingListViewModel(repo)
        val store = ViewModelStore().apply { put("shopping", vm) }
        try {
            runCurrent(); vm.openEditor(); vm.saveEditor()
            assertNotNull(vm.state.value.editorError)
            vm.editName(" Egg  white "); vm.editAmount("2"); vm.saveEditor(); runCurrent()
            assertEquals(" Egg  white ", vm.state.value.editor!!.name)
            assertNotNull(vm.state.value.editorError)
            fail = false; vm.saveEditor(); runCurrent()
            assertNull(vm.state.value.editor)
            assertEquals("Egg white", backing.observe().first().single().name)
            assertFalse(backing.observe().first().single().entries.single().edited)
        } finally { store.clear() }
    }

    @Test fun loadFailureIsNotEmptySuccessAndCanRecover() = runTest {
        var fail = true
        val repo = object : ShoppingListRepository {
            override fun observe() = flow<List<ShoppingItem>> { if (fail) error("read failed"); emit(added()) }
            override suspend fun change(change: ShoppingChange) = error("unused")
        }
        val vm = ShoppingListViewModel(repo)
        val store = ViewModelStore().apply { put("shopping", vm) }
        try {
            runCurrent(); assertFalse(vm.state.value.canChange)
            fail = false; vm.load(); runCurrent()
            assertTrue(vm.state.value.canChange); assertEquals(3, vm.state.value.items.size)
        } finally { store.clear() }
    }
}
