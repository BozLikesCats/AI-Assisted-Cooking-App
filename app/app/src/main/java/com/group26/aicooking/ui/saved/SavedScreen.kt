package com.group26.aicooking.ui.saved

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.recipe.CollectionRecipeCard
import com.group26.aicooking.ui.recipe.ContentStatus
import com.group26.aicooking.ui.recipe.RecipeCollectionAddFooter
import com.group26.aicooking.R

val LocalFavoriteSnackbarHost = staticCompositionLocalOf<SnackbarHostState?> { null }

@Composable
fun FavoriteButton(id: String, title: String, state: FavoritesUiState, animateSelection: Boolean = false, onClick: () -> Unit) {
    val saved = state.isFavorite(id)
    val busy = id in state.busyIds
    val description = stringResource(if (saved) R.string.saved_remove_description else R.string.saved_add_description, title)
    val status = stringResource(when {
        busy -> R.string.saved_saving_changes
        state.status != ContentStatus.READY -> R.string.saved_unavailable
        saved -> R.string.saved_status_saved
        else -> R.string.saved_status_not_saved
    })
    val iconModifier = if (animateSelection) {
        val scale = remember(id) { Animatable(1f) }
        var wasSaved by remember(id) { mutableStateOf(saved) }
        LaunchedEffect(scale, saved) {
            val justSaved = saved && !wasSaved
            wasSaved = saved
            if (justSaved) {
                scale.snapTo(.87f)
                scale.animateTo(1f, spring(dampingRatio = .42f, stiffness = Spring.StiffnessMedium))
            } else scale.snapTo(1f)
        }
        Modifier.graphicsLayer { scaleX = scale.value; scaleY = scaleX }
    } else Modifier
    IconToggleButton(saved, { onClick() }, enabled = state.canChange(id),
        modifier = Modifier.size(48.dp).testTag("favorite-$id").semantics {
            contentDescription = description
            stateDescription = status
        }) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        else Icon(if (saved) Icons.Default.Favorite else Icons.Default.FavoriteBorder, null, iconModifier,
            tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun SavedScreen(state: FavoritesUiState, onBrowse: () -> Unit, onOpen: (String) -> Unit,
    onRemove: (String) -> Unit, onRetry: () -> Unit, onSearch: (String) -> Unit) {
    CollectionScreen("saved-screen", stringResource(R.string.saved_title),
        isEmpty = state.status == ContentStatus.READY && state.recipes.isEmpty(),
        emptyIcon = Icons.Default.Favorite, emptyTitle = stringResource(R.string.saved_empty),
        emptyMessage = stringResource(R.string.saved_empty_hint), footer = {
            if (state.status == ContentStatus.READY) {
                RecipeCollectionAddFooter(stringResource(R.string.saved_add_recipe), onBrowse, "saved-add-recipe")
            }
        }) {
        if (state.recipes.isNotEmpty()) item { RecipeSearchField(state.query, onSearch) }
        when (state.status) {
            ContentStatus.LOADING -> item { LoadingState(stringResource(R.string.saved_loading)) }
            ContentStatus.ERROR -> item { ErrorState(stringResource(R.string.saved_load_failed),
                stringResource(R.string.saved_load_failed_hint), onRetry = onRetry) }
            ContentStatus.READY -> if (state.visible.isEmpty()) {
                item { Text(stringResource(R.string.saved_no_results)) }
            }
        }
        items(state.visible, key = { it.recipe.id }) { saved ->
            CollectionRecipeCard(saved.recipe, trailingAction = {
                FavoriteButton(saved.recipe.id, recipeTitle(saved.recipe), state) { onRemove(saved.recipe.id) }
            }) { onOpen(saved.recipe.id) }
        }
    }
}
