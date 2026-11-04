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
