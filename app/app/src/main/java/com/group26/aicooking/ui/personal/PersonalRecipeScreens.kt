package com.group26.aicooking.ui.personal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.group26.aicooking.R
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.ui.components.*
import com.group26.aicooking.ui.recipe.*
import com.group26.aicooking.ui.review.*
import com.group26.aicooking.ui.prototype.StepDraft
import com.group26.aicooking.ui.prototype.moveStep
import java.util.UUID

fun personalErrorResource(error: String?) = when (error) {
    "NAME_REQUIRED" -> R.string.personal_name_required
    "PERSONAL_RECIPE_NAME_CONFLICT" -> R.string.personal_name_conflict
    "CHANGE_REQUIRED" -> R.string.personal_change_required
    "INGREDIENT_REQUIRED" -> R.string.personal_ingredient_required
    "STEP_REQUIRED" -> R.string.personal_step_required
    "TIMER_INVALID" -> R.string.personal_timer_invalid
    "PERSONAL_RECIPE_DELETED" -> R.string.personal_deleted_conflict
    PERSONAL_RECIPE_DELETE_FAILED -> R.string.personal_delete_error
    "PERSONAL_RECIPE_SOURCE_CHANGED" -> R.string.personal_source_conflict
    "RECIPE_TOO_LARGE" -> R.string.personal_too_large
    else -> R.string.personal_storage_error
}

@Composable
fun PersonalRecipesScreen(state: PersonalRecipesState, model: PersonalRecipesViewModel, onBrowse: () -> Unit, onOpen: (String) -> Unit) {
    var pendingDeleteId by rememberSaveable { mutableStateOf<String?>(null) }
    val deleteFailed = state.error == PERSONAL_RECIPE_DELETE_FAILED
    val loadError = state.error.takeUnless { deleteFailed }
    CollectionScreen("personal-recipes-screen", stringResource(R.string.personal_title),
        isEmpty = !state.loading && loadError == null && state.recipes.isEmpty(),
        emptyIcon = Icons.Default.Edit, emptyTitle = stringResource(R.string.personal_empty),
        emptyMessage = stringResource(R.string.personal_empty_help), footer = {
            if (!state.loading && loadError == null) {
                RecipeCollectionAddFooter(stringResource(R.string.personal_add_recipe), onBrowse, "personal-add-recipe")
            }
        }) {
        if (state.recipes.isNotEmpty()) item { RecipeSearchField(state.query, model::search) }
        if (deleteFailed) item {
            Text(stringResource(R.string.personal_delete_error), color = MaterialTheme.colorScheme.error)
        }
        when {
            state.loading -> item { LoadingState(stringResource(R.string.personal_loading)) }
            loadError != null -> item { ErrorState(stringResource(personalErrorResource(loadError)), onRetry = model::load) }
            state.visible.isEmpty() -> item { Text(stringResource(R.string.personal_no_results)) }
        }
        items(state.visible, key = { it.id }) { value ->
            Column(Modifier.animateItem(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CollectionRecipeCard(value.recipe, trailingAction = {
                    IconButton({ pendingDeleteId = value.id },
                        Modifier.size(48.dp).testTag("personal-delete-${value.id}"), enabled = !state.busy,
                        colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) {
                        Icon(Icons.Outlined.Delete, stringResource(R.string.personal_delete_named, recipeTitle(value.recipe)),
                            Modifier.size(20.dp))
                    }
                }) { onOpen(value.id) }
                Text(stringResource(R.string.personal_source, value.original.recipe.title), style = MaterialTheme.typography.bodySmall)
                value.syncError?.let { Text(stringResource(personalErrorResource(it)), color = MaterialTheme.colorScheme.error) }
            }
        }
    }
    state.recipes.find { it.id == pendingDeleteId }?.let { recipe ->
        PersonalRecipeDeleteDialog(recipe.recipe, onDelete = {
            pendingDeleteId = null
            model.remove(recipe.id)
        }, onDismiss = { pendingDeleteId = null })
    }
}

@Composable
fun PersonalRecipeDetail(value: PersonalRecipe, state: PersonalRecipesState, onEdit: () -> Unit, onCopy: () -> Unit,
    onDelete: () -> Unit, onShopping: () -> Unit, onReview: () -> Unit, schedule: @Composable () -> Unit = {}) {
    var deleting by rememberSaveable(value.id) { mutableStateOf(false) }
    val original = remember(value.original) { RecipeSourceInput.fromSaved(value.original) }
    RecipeDetailScreen(value.recipe, false, source = RecipeSourceInput.fromPersonal(value).reviewSource(),
        shoppingControls = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryAction(stringResource(R.string.personal_add_shopping), onShopping, enabled = !state.busy)
                schedule()
            }
        },
        preparationControls = {
            Text(stringResource(R.string.personal_source, value.original.recipe.title))
            Row {
                Text(stringResource(R.string.personal_original), Modifier.weight(1f))
                RecipeSourceMenu(original.reviewSource(), original.rawTags, showOriginalText = true)
            }
            value.syncError?.let { Text(stringResource(personalErrorResource(it)), color = MaterialTheme.colorScheme.error) }
            state.error?.let { Text(stringResource(personalErrorResource(it)), color = MaterialTheme.colorScheme.error) }
            SecondaryAction(stringResource(R.string.personal_edit), onEdit, enabled = !state.busy)
            TextButton(onEdit, enabled = !state.busy) { Text(stringResource(R.string.personal_rename)) }
            SecondaryAction(stringResource(R.string.personal_copy), onCopy, enabled = !state.busy)
            TextButton({ deleting = true }, enabled = !state.busy) { Text(stringResource(R.string.personal_delete)) }
            Text(stringResource(R.string.personal_saved_local), style = MaterialTheme.typography.bodySmall)
        }, onStart = { onReview() })
    if (deleting) PersonalRecipeDeleteDialog(value.recipe, onDelete = {
        deleting = false
        onDelete()
    }, onDismiss = { deleting = false })
}

@Composable
private fun PersonalRecipeDeleteDialog(recipe: Recipe, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val typography = MaterialTheme.typography
    RecipeConfirmationDialog(stringResource(R.string.personal_delete_question), rememberVectorPainter(Icons.Outlined.Delete),
        stringResource(R.string.personal_delete_confirm), accent = Color(0xFF98503B), tag = "personal-delete",
        onConfirm = onDelete, onDismiss = onDismiss) {
        Text(recipeTitle(recipe), Modifier.testTag("personal-delete-name"), style = typography.titleMedium.copy(fontSize = 18.sp))
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.personal_delete_description), style = typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun PersonalRecipeEditor(state: PersonalRecipesState, model: PersonalRecipesViewModel, leaveRequested: Boolean,
    onDismissLeave: () -> Unit, onBack: () -> Unit, onSaved: (String) -> Unit) {
    val editor = state.editor ?: return
    val listState = rememberLazyListState()
    var askLeave by remember { mutableStateOf(false) }
    var expandedStep by rememberSaveable(editor.id) { mutableStateOf<String?>(null) }
    fun leave() { if (state.busy) return; if (editor.dirty) askLeave = true else { model.closeEditor(); onBack() } }
    BackHandler { leave() }
    LaunchedEffect(leaveRequested) { if (leaveRequested) { onDismissLeave(); leave() } }
    fun step(id: String, transform: (StepDraft) -> StepDraft) = model.edit { draft ->
        draft.copy(steps = draft.steps.map { if (it.stepId == id) transform(it) else it })
    }
    fun move(id: String, targetId: String) = model.edit { it.copy(steps = it.steps.moveStep(id, targetId)) }
    val reorder = rememberStepReorder(listState, ::move)
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            ScreenList("personal-recipe-editor", listState) {
                item {
                    Text(stringResource(R.string.personal_edit), style = MaterialTheme.typography.headlineMedium)
                    Text(stringResource(R.string.personal_source, editor.original.recipe.title))
                    Text(stringResource(R.string.personal_change_hint), style = MaterialTheme.typography.bodySmall)
                }
                item { OutlinedTextField(editor.title, { text -> model.edit { it.copy(title = text) } },
                    Modifier.fillMaxWidth().testTag("personal-name"), label = { Text(stringResource(R.string.personal_name)) },
                    enabled = !state.busy, singleLine = true) }
                state.error?.let { error -> item { Text(stringResource(personalErrorResource(error)), Modifier.testTag("personal-error"), color = MaterialTheme.colorScheme.error) } }
                val latest = state.recipes.find { it.id == editor.base?.id }
                if (editor.base != null && latest != null && latest.contentVersion != editor.base.contentVersion) item {
                    Notice(stringResource(R.string.personal_remote_changed))
                }
                item { Text(stringResource(R.string.personal_ingredients), style = MaterialTheme.typography.titleLarge) }
                items(editor.ingredients, key = { "ingredient:${it.id}" }) { ingredient ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedTextField(ingredient.name, { text -> model.edit { it.copy(ingredients = it.ingredients.map { row -> if (row.id == ingredient.id) row.copy(name = text) else row }) } },
                            Modifier.fillMaxWidth(), enabled = !state.busy, label = { Text(stringResource(R.string.personal_ingredient_name)) })
                        OutlinedTextField(ingredient.amount, { text -> model.edit { it.copy(ingredients = it.ingredients.map { row -> if (row.id == ingredient.id) row.copy(amount = text) else row }) } },
                            Modifier.fillMaxWidth().testTag("personal-amount-${ingredient.id}"), enabled = !state.busy, label = { Text(stringResource(R.string.personal_amount)) })
                        TextButton({ model.edit { it.copy(ingredients = it.ingredients.filterNot { row -> row.id == ingredient.id }) } }, enabled = !state.busy) { Text(stringResource(R.string.personal_remove)) }
                    }
                }
                item { SecondaryAction(stringResource(R.string.personal_add_ingredient), {
                    model.edit { it.copy(ingredients = it.ingredients + Ingredient("", id = UUID.randomUUID().toString())) }
                }, enabled = !state.busy) }
                item { Text(stringResource(R.string.personal_steps), style = MaterialTheme.typography.titleLarge) }
                editor.steps.forEachIndexed { index, draft -> item(key = stepListKey(draft.stepId)) {
                    ReviewStepCard(draft, index, StepErrors(), expandedStep == draft.stepId, false, 0, {},
                        { expandedStep = if (expandedStep == draft.stepId) null else draft.stepId },
                        onChange = { step(draft.stepId, it) },
                        onRemove = { model.edit { it.copy(steps = it.steps.filterNot { row -> row.stepId == draft.stepId }) } },
                        showOrigin = false, enabled = !state.busy,
                        modifier = reorder.itemOffset(draft.stepId)
                            .then(if (reorder.draggedId == draft.stepId) Modifier else Modifier.animateItem()),
                        reorderHandle = {
                            StepReorderHandle(draft.stepId, index + 1, editor.steps.getOrNull(index - 1)?.stepId,
                                editor.steps.getOrNull(index + 1)?.stepId, !state.busy, reorder, ::move)
                        })
                } }
                item { SecondaryAction(stringResource(R.string.personal_add_step), {
                    val id = "step-${UUID.randomUUID()}"
                    model.edit { it.copy(steps = it.steps + StepDraft(id)) }; expandedStep = id
                }, enabled = !state.busy) }
                if (editor.base != null) item { SecondaryAction(stringResource(R.string.personal_copy), model::copyAsNew, enabled = !state.busy) }
                else item { Text(stringResource(R.string.personal_copy_notice), style = MaterialTheme.typography.bodySmall) }
            }
        }
        ActionFooter {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                PrimaryAction(stringResource(if (editor.base == null) R.string.personal_save else R.string.personal_save_changes),
                    { model.save(onSaved) }, Modifier.testTag("personal-save"), enabled = !state.busy)
            }
        }
    }
    if (askLeave) AlertDialog(onDismissRequest = { askLeave = false }, title = { Text(stringResource(R.string.personal_leave_title)) },
        text = { Text(stringResource(R.string.personal_leave_text)) },
        confirmButton = { TextButton({ askLeave = false; model.save(onSaved) }) { Text(stringResource(R.string.personal_save_changes)) } },
        dismissButton = { Column {
            TextButton({ askLeave = false; model.closeEditor(); onBack() }) { Text(stringResource(R.string.personal_discard)) }
            TextButton({ askLeave = false }) { Text(stringResource(R.string.personal_keep_editing)) }
        } })
}
