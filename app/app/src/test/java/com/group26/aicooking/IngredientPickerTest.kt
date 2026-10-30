package com.group26.aicooking

import com.group26.aicooking.data.remote.themealdb.CatalogRecipeDataSource
import com.group26.aicooking.ui.whatcanicook.ingredientChoices
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class IngredientPickerTest {
    @Test fun everySuggestedIngredientCanFindRecipesInTheCatalogue() = runBlocking {
        val source = CatalogRecipeDataSource()
        val names = ingredientChoices.values.flatten()
        assertEquals(names.size, names.toSet().size)
        val unsupported = names.filter { source.findByIngredient(it).isEmpty() }
        assertTrue("No catalogue recipes for: $unsupported", unsupported.isEmpty())
    }
}
