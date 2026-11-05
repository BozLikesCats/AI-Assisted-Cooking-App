package com.group26.aicooking

import androidx.lifecycle.ViewModelStore
import com.group26.aicooking.ai.FixedAiGatewayClient
import com.group26.aicooking.data.demo.InMemoryShoppingListRepository
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.ShoppingListRepository
import com.group26.aicooking.ui.preparation.*
import com.group26.aicooking.ui.prototype.ReviewedRecipePreview
import com.group26.aicooking.ui.shopping.ShoppingListViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.*
import org.junit.Assert.*

class PreparationShoppingTest {
    @get:Rule val main = MainDispatcherRule()
    private val store = ViewModelStore()
    private val recipe = Recipe("soup", "Soup", ingredients = listOf(Ingredient(" ", "skip"),
        Ingredient(" Onion ", "1"), Ingredient("onion", "2 for garnish"), Ingredient("Milk", ""), Ingredient("Salt", "1 tsp")),
        steps = listOf(Step("step", "Chop the onion.")))
    private fun preview(id: String = "submission") = ReviewedRecipePreview(id, recipe, "source", "v1", "Chop the onion.", emptyMap())
    private fun model() = PreparationChecklistViewModel(FixedAiGatewayClient()).also { store.put("prep", it); it.open(preview(), "key", 0) }
    private fun apply(before: List<ShoppingItem>, change: ShoppingChange) = changeShoppingList(before, change, 100)
    @After fun close() { store.clear() }

    @Test fun rowSelectionKeepsOriginalIdentityAndAmountsBeforeFiltering() {
        val all = shoppingEntries(recipe)
        val selected = shoppingEntries(recipe, ingredientIndices = setOf(2, 3, 99))
        assertEquals(all.slice(1..2), selected)
        assertEquals(listOf("2 for garnish", ""), selected.map { it.amount })
        assertEquals(listOf(all[1]), shoppingEntries(recipe, missingNames = listOf("ONION"), ingredientIndices = setOf(2, 3)))
        assertTrue(shoppingEntries(recipe, ingredientIndices = emptySet()).isEmpty())
        val before = apply(emptyList(), ShoppingChange.Add(selected))
        assertEquals(2, before.sumOf { it.entries.size })
        val after = apply(before, ShoppingChange.Add(all))
        assertEquals(all.size, after.sumOf { it.entries.size })
        assertEquals(after, apply(after, ShoppingChange.Add(selected, markToBuy = true)))
    }

    @Test fun onlyExplicitUncheckedIngredientRowsCanBeSelectedAndSessionReentryPreservesThem() {
        val vm = model()
        vm.toggle("ingredient:1")
        vm.openEditor(); vm.editText("Bring a bowl"); vm.saveEditor()
        vm.openShoppingSelection()
        assertTrue(vm.state.value.selectedShoppingEntries.isEmpty())
        val all = shoppingEntries(recipe)
        assertEquals(all.drop(1), vm.state.value.shoppingCandidates)
        vm.toggleShoppingSelection(all[0].id) // Ready: not eligible.
        vm.toggleShoppingSelection("manual:unknown")
        assertTrue(vm.state.value.selectedShoppingEntries.isEmpty())
        vm.toggleShoppingSelection(all[1].id)
        vm.open(preview(), "key", 0)
        assertEquals(listOf(all[1]), vm.state.value.selectedShoppingEntries)
        assertEquals(1, vm.state.value.ready)
        assertEquals(setOf(all[1].id), vm.state.value.shoppingSelection!!.selectedIds)
        vm.closeShoppingSelection(); vm.openShoppingSelection()
        assertTrue(vm.state.value.selectedShoppingEntries.isEmpty())
        vm.toggleShoppingSelection(all[1].id); vm.toggle("ingredient:2")
        assertTrue(vm.state.value.selectedShoppingEntries.isEmpty())
        vm.open(preview("new-submission"), "key", 1)
        assertNull(vm.state.value.shoppingSelection); assertEquals(0, vm.state.value.ready)
        assertEquals(recipe, vm.state.value.snapshot!!.recipe)
    }

    @Test fun existingIngredientsCannotBeSelectedAndShoppingChangesRemoveStaleSelections() {
        val vm = model(); vm.openShoppingSelection()
        val all = shoppingEntries(recipe)
        var items = apply(emptyList(), ShoppingChange.Add(listOf(all[0])))
        for (purchased in listOf(false, true)) {
            items = apply(items, ShoppingChange.Purchased("onion", purchased))
            vm.toggleShoppingSelection(all[0].id, items)
            vm.toggleShoppingSelection(all[1].id, items) // Another row with the same normalized ingredient.
            assertTrue(vm.state.value.selectedShoppingEntries.isEmpty())
        }
        items = apply(items, ShoppingChange.Edit(all[0].id, "Shallot", "3"))
        vm.toggleShoppingSelection(all[0].id, items) // Stable ID still blocks the renamed requirement.
        assertTrue(vm.state.value.selectedShoppingEntries.isEmpty())
        vm.toggleShoppingSelection(all[2].id, items)
        assertEquals(listOf(all[2]), vm.state.value.shoppingEntriesToAdd(items))
        items = apply(items, ShoppingChange.Add(listOf(manualShoppingEntry(" MILK ", "200 ml"))))
        assertTrue(vm.state.value.shoppingEntriesToAdd(items).isEmpty()) // Submit guard works before the observer runs.
        vm.onShoppingListChanged(items)
        assertTrue(vm.state.value.shoppingSelection!!.selectedIds.isEmpty())
        vm.onShoppingListChanged(emptyList())
        assertTrue(vm.state.value.shoppingSelection!!.selectedIds.isEmpty()) // Removal does not resurrect the old choice.
        vm.toggleShoppingSelection(all[2].id, emptyList())
        assertEquals(listOf(all[2]), vm.state.value.shoppingEntriesToAdd(emptyList()))
    }

    @Test fun confirmedReopeningPreservesEditsAmountsAndUnselectedPurchasedGroups() {
        val all = shoppingEntries(recipe)
        var items = apply(emptyList(), ShoppingChange.Add(all))
        items = apply(items, ShoppingChange.Edit(all[1].id, "Shallot", "3"))
        items = apply(items, ShoppingChange.Purchased("shallot", true))
        items = apply(items, ShoppingChange.Purchased("milk", true))
        val before = items
        assertEquals("shallot", shoppingItemFor(all[1], items)!!.key)
        assertEquals(before, apply(items, ShoppingChange.Add(listOf(all[1])))) // Details still preserve purchased.
        items = apply(items, ShoppingChange.Add(listOf(all[1]), markToBuy = true))
        assertFalse(items.single { it.key == "shallot" }.purchased)
        assertTrue(items.single { it.key == "milk" }.purchased)
        assertEquals(before.flatMap { it.entries }, items.flatMap { it.entries })
        assertEquals("3", items.single { it.key == "shallot" }.entries.single().amount)
        assertEquals(items, apply(items, ShoppingChange.Add(listOf(all[1]), markToBuy = true)))
    }

    @Test fun sharedIngredientReopensAsOneGroupAndNewRequirementKeepsAmountAggregation() {
        val first = recipe.copy(ingredients = listOf(Ingredient("Onion", "1")))
        val second = first.copy(id = "salad", title = "Salad", ingredients = listOf(Ingredient("onion", "2")))
        var items = apply(emptyList(), ShoppingChange.Add(shoppingEntries(first) + shoppingEntries(second)))
        items = apply(items, ShoppingChange.Purchased("onion", true))
        items = apply(items, ShoppingChange.Add(shoppingEntries(first), markToBuy = true))
        assertFalse(items.single().purchased); assertEquals("3", items.single().amountSummary)
        assertEquals("shared", shoppingSections(items).single().id)
        val third = first.copy(id = "curry", title = "Curry")
        items = apply(items, ShoppingChange.Add(shoppingEntries(third), markToBuy = true))
        assertEquals("4", items.single().amountSummary); assertEquals(3, items.single().entries.size)
    }

    @Test fun failedWriteRetainsFrozenSelectionAndRetryDoesNotDuplicateOrOverwrite() = runTest {
        val repo = InMemoryShoppingListRepository()
        val selected = shoppingEntries(recipe, ingredientIndices = setOf(2))
        var fail = true; var writes = 0
        val gate = CompletableDeferred<Unit>()
        val flaky = object : ShoppingListRepository {
            override fun observe() = repo.observe()
            override suspend fun change(change: ShoppingChange): Int {
                writes++; gate.await(); if (fail) error("Offline disk fixture")
                return repo.change(change)
            }
        }
        val shopping = ShoppingListViewModel(flaky).also { store.put("shopping", it) }
        val vm = model(); vm.toggle("ingredient:1"); vm.openShoppingSelection(); vm.toggleShoppingSelection(selected.single().id)
        shopping.addMissing(vm.state.value.shoppingEntriesToAdd(shopping.state.value.items))
        shopping.addMissing(vm.state.value.shoppingEntriesToAdd(shopping.state.value.items))
        vm.closeShoppingSelection(); vm.open(preview("different"), "key", 1)
        assertEquals(1, writes); gate.complete(Unit)
        assertEquals("Retry", shopping.state.value.message!!.action)
        assertTrue(repo.observe().first().isEmpty())
        fail = false; shopping.retryMessage(shopping.state.value.message!!.id)
        assertEquals(2, writes)
        assertFalse(repo.observe().first().single().purchased)
        assertEquals(selected.single().id, repo.observe().first().single().entries.single().id)
        assertEquals("Added 1 items to shopping list", shopping.state.value.message!!.text)
        assertEquals(0, vm.state.value.ready); assertFalse(shopping.state.value.busy)
    }

    @Test fun finalCookingHandoffClosesPickerAndStopsFurtherShoppingSelection() {
        val vm = model(); vm.openShoppingSelection()
        vm.toggleShoppingSelection(vm.state.value.shoppingCandidates.first().id)
        assertTrue(vm.beginStart(confirmed = true)); assertNull(vm.state.value.shoppingSelection)
        vm.openShoppingSelection(); assertNull(vm.state.value.shoppingSelection)
    }
}
