package com.group26.aicooking.ui.startup

import com.group26.aicooking.ui.components.appLabel
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.group26.aicooking.domain.model.Recipe
import com.group26.aicooking.ui.components.PrimaryAction
import com.group26.aicooking.ui.components.RecipeImage
import com.group26.aicooking.R

@Composable
fun NoStartupMatchesDialog(onDismiss: () -> Unit, onAdjust: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.safeDrawingPadding().padding(24.dp)) {
            Surface(Modifier.widthIn(max = 400.dp).fillMaxWidth().heightIn(max = maxHeight)
                .testTag("startup-no-matches"), shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                        Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                            Icon(painterResource(R.drawable.ic_preference_bowl), null, Modifier.size(44.dp),
                                tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Text(stringResource(R.string.startup_no_matches_title), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    Text(stringResource(R.string.startup_no_matches_message),
                        style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Button(onAdjust, Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("startup-adjust-preferences"),
                            shape = RoundedCornerShape(28.dp), contentPadding = PaddingValues(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary)) {
                            Text(stringResource(R.string.startup_adjust_preferences))
                        }
                        TextButton(onDismiss, Modifier.heightIn(min = 48.dp).testTag("startup-skip")) {
                            Text(stringResource(R.string.startup_skip))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StartupRecommendationDialog(recipe: Recipe, kind: StartupRecommendationKind, onDismiss: () -> Unit, onOpen: () -> Unit,
    favoriteControls: @Composable () -> Unit, snackbar: SnackbarHostState) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.safeDrawingPadding().padding(16.dp)) {
            val imageHeight = if (maxHeight < 400.dp) 80.dp else 160.dp
            Surface(Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(max = maxHeight)
                .testTag("startup-recommendation"), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(appLabel(kind.title),
                            Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        favoriteControls()
                        IconButton(onDismiss, Modifier.size(48.dp).testTag("startup-recommendation-close")) {
                            Icon(Icons.Default.Close, stringResource(R.string.startup_close_suggestion))
                        }
                    }
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                        .testTag("startup-recommendation-content"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        RecipeImage(recipe, Modifier.fillMaxWidth().height(imageHeight)
                            .clip(RoundedCornerShape(16.dp)))
                        Text(com.group26.aicooking.ui.components.recipeTitle(recipe), Modifier.testTag("startup-recommendation-title").semantics { heading() },
                            style = MaterialTheme.typography.headlineSmall)
                        if (recipe.category.isNotBlank()) Text(stringResource(R.string.startup_category, com.group26.aicooking.ui.components.catalogLabel(recipe.category)))
                        if (recipe.cuisine.isNotBlank()) Text(stringResource(R.string.startup_cuisine, com.group26.aicooking.ui.components.catalogLabel(recipe.cuisine)))
                        Text(com.group26.aicooking.ui.components.localRecipeTime(recipe), Modifier.testTag("startup-recommendation-time"),
                            color = MaterialTheme.colorScheme.primary)
                    }
                    PrimaryAction(stringResource(R.string.action_view_recipe), onOpen, Modifier.testTag("startup-recommendation-open"))
                    com.group26.aicooking.ui.components.LocalizedSnackbarHost(snackbar)
                }
            }
        }
    }
}
