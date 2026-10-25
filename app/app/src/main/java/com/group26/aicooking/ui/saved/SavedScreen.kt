package com.group26.aicooking.ui.saved

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.recipe.CollectionRecipeCard

@Composable
fun SavedScreen(state: SavedRecipesState = SavedRecipesState(), persistent: Boolean = false,
    onOpen: (SavedRecipeItem) -> Unit = {}, onRemove: (String) -> Unit = {}, onRetry: () -> Unit = {}, onBrowse: () -> Unit) {
    var removing by remember { mutableStateOf<SavedRecipeItem?>(null) }
    ScreenList("saved-screen") {
        item { PageHeading("Your collection", "Saved recipes") }
        if (!persistent) item { Notice("Local storage is disabled in this isolated preview.") }
        when {
            state.loading -> item { LoadingState("Loading saved recipes…") }
            state.loadFailed -> item { ErrorState("Saved recipes could not be loaded", "Your saved data has not been deleted.", onRetry = onRetry) }
            state.recipes.isEmpty() -> item { EmptyState("No saved recipes yet", "Save a recipe from its details to keep a copy on this device.") }
            else -> items(state.recipes, key = { it.record.recipeId }) { item ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (item.snapshot != null) {
                        CollectionRecipeCard(item.snapshot.source.recipe) { onOpen(item) }
                        Text(if (item.snapshot.reviewed != null) "Includes your reviewed steps · Available offline"
                            else "Saved recipe text · Available offline", style = MaterialTheme.typography.bodySmall)
                    } else {
                        EmptyState(item.record.title, "This saved copy could not be read. Remove it only if you want to discard it.")
                    }
                    TextButton({ removing = item }, enabled = !state.busy,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("remove-saved-${item.record.recipeId}")) { Text("Remove from Saved") }
                }
            }
        }
        state.message?.let { item { Notice(it) } }
        item { PrimaryAction("Browse recipes", onBrowse) }
    }
    removing?.let { item -> RemoveSavedDialog(item.record.title,
        { onRemove(item.record.recipeId); removing = null }, { removing = null }) }
}

@Composable
fun SaveRecipeControls(state: SavedRecipesState, recipeId: String, title: String, onSave: () -> Unit,
    onRemove: (String) -> Unit, allowUpdate: Boolean = false) {
    val saved = state.recipes.any { it.record.recipeId == recipeId }
    var removing by remember(recipeId) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!saved || allowUpdate) SecondaryAction(if (saved) "Update saved recipe" else "Save recipe", onSave,
            Modifier.testTag("save-recipe"), enabled = !state.loading && !state.loadFailed && !state.busy)
        if (saved) TextButton({ removing = true }, enabled = !state.busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("unsave-recipe")) { Text("Remove from Saved") }
        if (state.loadFailed) Notice("Saved recipes could not be loaded. Open Saved to retry.")
        state.message?.let { Notice(it) }
    }
    if (removing) RemoveSavedDialog(title, { onRemove(recipeId); removing = false }, { removing = false })
}

@Composable
private fun RemoveSavedDialog(title: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmationDialog("Remove saved recipe?", "Remove the saved copy of $title, including any saved edits? Your current cooking session is kept.",
        "Remove", onConfirm, onDismiss)
}
