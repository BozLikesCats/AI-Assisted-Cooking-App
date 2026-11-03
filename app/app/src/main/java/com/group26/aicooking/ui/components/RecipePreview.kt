package com.group26.aicooking.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.group26.aicooking.domain.model.Recipe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private class RecipePreviewRequest(val recipe: Recipe, val openRecipe: () -> Unit)
private val LocalRecipePreview = staticCompositionLocalOf<((RecipePreviewRequest) -> Unit)?> { null }

/** The image opens a preview; the rest of its card keeps the existing detail action. */
@Composable
fun PreviewRecipeImage(recipe: Recipe, onOpenRecipe: () -> Unit, modifier: Modifier = Modifier) {
    val preview = LocalRecipePreview.current
    Box(modifier.clip(RoundedCornerShape(20.dp))
        .clickable(role = Role.Button, onClickLabel = "Preview ${recipe.title}") {
            if (preview != null) preview(RecipePreviewRequest(recipe, onOpenRecipe)) else onOpenRecipe()
        }.testTag("recipe-preview-image-${recipe.id}")) {
        RecipeImage(recipe, Modifier.matchParentSize())
    }
}

@Composable
fun RecipePreviewHost(loadRecipe: suspend (Recipe) -> Recipe? = { it },
    selectedFlavors: Set<String> = emptySet(), content: @Composable () -> Unit) {
    var request by remember { mutableStateOf<RecipePreviewRequest?>(null) }
    val loader by rememberUpdatedState(loadRecipe)
    CompositionLocalProvider(LocalRecipePreview provides { request = it }) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { content() }
    }
    val target = request ?: return
    key(target) {
        var recipe by remember { mutableStateOf<Recipe?>(null) }
        var loading by remember { mutableStateOf(true) }
        var attempt by remember { mutableIntStateOf(0) }
        LaunchedEffect(attempt) {
            loading = true
            try {
                val loaded = loader(target.recipe)?.takeIf { it.id == target.recipe.id }
                currentCoroutineContext().ensureActive()
                recipe = loaded
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                recipe = null
            } finally { loading = false }
        }
        Dialog(onDismissRequest = { request = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            BoxWithConstraints(Modifier.padding(16.dp)) {
                Surface(Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(max = maxHeight)
                    .testTag("recipe-preview-${target.recipe.id}"), shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(target.recipe.title, Modifier.weight(1f).padding(start = 8.dp).semantics { heading() },
                                style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            IconButton({ request = null }, Modifier.size(48.dp).testTag("recipe-preview-close")) {
                                Icon(Icons.Default.Close, contentDescription = "Close recipe preview")
                            }
                        }
                        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                            .testTag("recipe-preview-content")) {
                            val loaded = recipe
                            when {
                                loading -> LoadingState("Loading recipe…")
                                loaded != null -> RecipeInformationCard(loaded, selectedFlavors)
                                else -> ErrorState("Preview unavailable", "Try again or open the recipe.",
                                    onRetry = { attempt++ })
                            }
                        }
                        PrimaryAction("View recipe", {
                            request = null
                            target.openRecipe()
                        }, Modifier.testTag("recipe-preview-open"), enabled = !loading)
                    }
                }
            }
        }
    }
}
