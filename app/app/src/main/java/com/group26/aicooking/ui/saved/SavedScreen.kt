package com.group26.aicooking.ui.saved

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.dp
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.recipe.CollectionRecipeCard
import com.group26.aicooking.ui.recipe.ContentStatus
import com.group26.aicooking.R

val LocalFavoriteSnackbarHost = staticCompositionLocalOf<SnackbarHostState?> { null }

@Composable
fun FavoriteButton(id: String, title: String, state: FavoritesUiState, onClick: () -> Unit) {
    val saved = state.isFavorite(id)
    val busy = id in state.busyIds
    IconToggleButton(saved, { onClick() }, enabled = state.canChange(id),
        modifier = Modifier.size(48.dp).testTag("favorite-$id").semantics {
            contentDescription = if (saved) "Remove $title from saved recipes" else "Save $title"
            stateDescription = when {
                busy -> "Saving changes"
                state.status != ContentStatus.READY -> "Saved recipes unavailable"
                saved -> "Saved"
                else -> "Not saved"
            }
        }) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        else Icon(if (saved) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null,
            tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun SavedScreen(state: FavoritesUiState, onBrowse: () -> Unit, onOpen: (String) -> Unit,
    onRemove: (String) -> Unit, onRetry: () -> Unit, onSearch: (String) -> Unit) {
    ScreenList("saved-screen") {
        item { Text("Saved recipes", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge) }
        item { RecipeSearchField(state.query, onSearch) }
        if (state.query.isNotEmpty()) item {
            TextButton({ onSearch("") }) { Text(stringResource(R.string.browse_clear_search)) }
        }
        when (state.status) {
            ContentStatus.LOADING -> item { LoadingState("Loading saved recipes…") }
            ContentStatus.ERROR -> item { ErrorState("Saved recipes could not be loaded",
                "Your saved recipes have not been deleted.", onRetry = onRetry) }
            ContentStatus.READY -> if (state.recipes.isEmpty()) {
                item { EmptyState("No saved recipes yet", "Save a recipe to find it here.") }
                item { PrimaryAction("Browse recipes", onBrowse) }
            } else if (state.visible.isEmpty()) {
                item { Text(stringResource(R.string.saved_no_results)) }
            }
        }
        items(state.visible, key = { it.recipe.id }) { saved ->
            CollectionRecipeCard(saved.recipe, trailingAction = {
                FavoriteButton(saved.recipe.id, saved.recipe.title, state) { onRemove(saved.recipe.id) }
            }) { onOpen(saved.recipe.id) }
        }
    }
}
