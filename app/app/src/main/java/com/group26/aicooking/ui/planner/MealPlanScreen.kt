package com.group26.aicooking.ui.planner

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.group26.aicooking.R
import com.group26.aicooking.domain.model.*
import com.group26.aicooking.domain.repository.MealPlanUpdate
import com.group26.aicooking.ui.components.RecipeImage
import com.group26.aicooking.ui.components.ScreenList
import com.group26.aicooking.ui.components.TonalToolButton
import com.group26.aicooking.ui.components.catalogLabel
import com.group26.aicooking.ui.components.primaryActionColors
import com.group26.aicooking.ui.components.recipeTitle
import com.group26.aicooking.ui.recipe.ContentStatus
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun MealPlanScreen(
    initialDate: LocalDate,
    state: MealPlanState,
    model: MealPlanViewModel,
    onPick: (MealSlot) -> Unit,
    onGroceries: (LocalDate) -> Unit,
) {
    var dateText by rememberSaveable(initialDate) { mutableStateOf(initialDate.toString()) }
    val date = LocalDate.parse(dateText)
    var edit by remember { mutableStateOf<MealPlanEdit?>(null) }
    ScreenList("meal-plan-screen") {
        item {
            WeekPicker(date, state.meals) { dateText = it.toString() }
        }
        if (state.status == ContentStatus.READY) {
            items(Meal.entries, key = { it.name }) { meal ->
                val slot = MealSlot(date, meal)
                val recipe = state.meals[slot]
                MealCard(meal, recipe, onPick = { onPick(slot) },
                    onRemove = { edit = MealPlanEdit(slot, recipe, null) })
            }
            item {
                Button({ onGroceries(date) }, Modifier.fillMaxWidth().testTag("meal-plan-groceries"),
                    colors = primaryActionColors()) {
                    Icon(Icons.Default.ShoppingCart, null)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.planner_groceries))
                }
            }
        } else item { MealPlanStatus(state.status, model::load) }
    }
    edit?.let { MealPlanEditDialog(it, model, onDismiss = { edit = null }, onSaved = { edit = null }) }
}

@Composable
private fun MealCard(meal: Meal, recipe: Recipe?, onPick: () -> Unit, onRemove: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = mealLabel(meal)
    val modifier = Modifier.fillMaxWidth().testTag("meal-slot-${meal.name}")
    if (recipe == null) {
        Surface(onClick = onPick, modifier = modifier, shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
            Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                MealIllustration(meal)
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.planner_choose), style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant)
                }
                Icon(Icons.Default.Add, null, tint = colors.primary)
            }
        }
    } else {
        Surface(modifier, shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
            Row(Modifier.padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                RecipeImage(recipe, Modifier.size(60.dp).clip(RoundedCornerShape(14.dp)))
                Column(Modifier.padding(start = 10.dp).weight(1f)) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = colors.primary)
                    Text(recipeTitle(recipe), style = MaterialTheme.typography.bodyLarge,
                        maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onPick, Modifier.testTag("meal-change-${meal.name}")) {
                    Icon(Icons.Default.Edit, stringResource(R.string.planner_change, label), tint = colors.primary)
                }
                IconButton(onRemove, Modifier.testTag("meal-remove-${meal.name}")) {
                    Icon(Icons.Default.Delete, stringResource(R.string.planner_remove, label), tint = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun MealGroceriesScreen(date: LocalDate, state: MealPlanState, onRetry: () -> Unit) {
    val meals = state.meals
    val ingredients = remember(meals, date) { weeklyIngredients(meals, date) }
    ScreenList("meal-groceries-screen") {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.ShoppingCart, null, tint = MaterialTheme.colorScheme.primary)
                Text(weekLabel(date), style = MaterialTheme.typography.titleMedium)
            }
        }
        when {
            state.status != ContentStatus.READY -> item { MealPlanStatus(state.status, onRetry) }
            ingredients.isEmpty() -> item { Text(stringResource(R.string.planner_empty_groceries)) }
            else -> items(ingredients, key = { it.key }) { ingredient ->
                Surface(Modifier.fillMaxWidth().testTag("meal-grocery-${ingredient.key}"),
                    shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(catalogLabel(ingredient.name).replaceFirstChar { it.uppercase() }, Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge)
                        val amounts = ingredient.amounts.map {
                            if (it.isBlank()) stringResource(R.string.shopping_amount_unspecified) else it
                        }
                        Text(catalogLabel(shoppingAmountSummary(amounts)), Modifier.weight(1f), textAlign = TextAlign.End,
                            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScheduleRecipeButton(recipe: Recipe, state: MealPlanState, model: MealPlanViewModel, onSaved: (LocalDate) -> Unit) {
    var open by rememberSaveable(recipe.id) { mutableStateOf(false) }
    var dateText by rememberSaveable(recipe.id) { mutableStateOf(LocalDate.now().toString()) }
    var edit by remember(recipe.id) { mutableStateOf<MealPlanEdit?>(null) }
    TonalToolButton(stringResource(R.string.planner_add), { dateText = LocalDate.now().toString(); open = true },
        { Icon(Icons.Default.DateRange, null, Modifier.size(20.dp)) },
        Modifier.fillMaxWidth().testTag("recipe-schedule"), enabled = recipe.canPlanMeal())
    if (open) ModalBottomSheet(onDismissRequest = { open = false }, containerColor = MaterialTheme.colorScheme.background) {
        val date = LocalDate.parse(dateText)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(recipeTitle(recipe), style = MaterialTheme.typography.titleLarge)
            WeekPicker(date, state.meals) { dateText = it.toString() }
            if (state.status == ContentStatus.READY) Meal.entries.forEach { meal ->
                val slot = MealSlot(date, meal)
                val current = state.meals[slot]
                Surface(onClick = { edit = MealPlanEdit(slot, current, recipe) },
                    modifier = Modifier.fillMaxWidth().testTag("schedule-${meal.name}"), shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        MealIllustration(meal)
                        Column(Modifier.weight(1f)) {
                            Text(mealLabel(meal), style = MaterialTheme.typography.bodyLarge)
                            if (current != null) Text(recipeTitle(current), style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(if (current == null) Icons.Default.Add else Icons.Default.Edit, null,
                            tint = MaterialTheme.colorScheme.primary)
                    }
                }
            } else MealPlanStatus(state.status, model::load)
        }
    }
    edit?.let { pending ->
        MealPlanEditDialog(pending, model, onDismiss = { edit = null }, onSaved = {
            edit = null
            open = false
            onSaved(pending.slot.date)
        })
    }
}

internal data class MealPlanEdit(val slot: MealSlot, val current: Recipe?, val next: Recipe?)

@Composable
internal fun MealPlanEditDialog(edit: MealPlanEdit, model: MealPlanViewModel, onDismiss: () -> Unit, onSaved: () -> Unit) {
    var busy by remember(edit) { mutableStateOf(false) }
    var error by remember(edit) { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val title = when {
        edit.next == null -> R.string.planner_confirm_remove
        edit.current != null && edit.current != edit.next -> R.string.planner_confirm_replace
        else -> R.string.planner_add
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        icon = { Icon(if (edit.next == null) Icons.Default.Delete else Icons.Default.DateRange, null) },
        title = { Text(stringResource(title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(slotLabel(edit.slot), color = MaterialTheme.colorScheme.primary)
                Text(recipeTitle(checkNotNull(edit.next ?: edit.current)))
                error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton({
                busy = true
                error = null
                scope.launch {
                    try {
                        if (model.update(edit.slot, edit.current, edit.next) == MealPlanUpdate.CONFLICT)
                            error = R.string.planner_conflict
                        else onSaved()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        error = R.string.planner_save_error
                    } finally { busy = false }
                }
            }, Modifier.testTag("meal-plan-confirm"), enabled = !busy && error != R.string.planner_conflict) {
                Text(stringResource(if (edit.next == null) R.string.personal_remove else R.string.action_save))
            }
        },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text(stringResource(R.string.personal_cancel)) } },
    )
}

@Composable
private fun WeekPicker(date: LocalDate, meals: Map<MealSlot, Recipe>, onDate: (LocalDate) -> Unit) {
    val start = weekStart(date)
    val colors = MaterialTheme.colorScheme
    val weekdayFormatter = DateTimeFormatter.ofPattern("EEE", LocalConfiguration.current.locales[0])
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ onDate(date.minusWeeks(1)) }, Modifier.testTag("meal-plan-previous-week")) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.planner_previous_week))
            }
            Text(weekLabel(date), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
            IconButton({ onDate(date.plusWeeks(1)) }, Modifier.testTag("meal-plan-next-week")) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.planner_next_week))
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cell = ((maxWidth - 24.dp) / 7).coerceAtLeast(44.dp)
            Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(7) { index ->
                    val day = start.plusDays(index.toLong())
                    val selected = day == date
                    val planned = Meal.entries.map { MealSlot(day, it) in meals }
                    val count = planned.count { it }
                    val description = dateLabel(day, "EEEEMMMd")
                    val status = pluralStringResource(R.plurals.planner_day_meals, count, count)
                    Column(Modifier.width(cell).clip(RoundedCornerShape(14.dp))
                        .background(if (selected) colors.primaryContainer else colors.surfaceContainerLow)
                        .selectable(selected, role = Role.Tab, onClick = { onDate(day) })
                        .testTag("meal-plan-day-$index").semantics {
                            contentDescription = description
                            stateDescription = status
                        }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(day.format(weekdayFormatter), style = MaterialTheme.typography.labelSmall, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.clearAndSetSemantics {})
                        Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.clearAndSetSemantics {})
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            planned.forEach { assigned ->
                                Box(Modifier.size(4.dp).background(if (assigned) colors.primary else colors.outlineVariant, CircleShape))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MealIllustration(meal: Meal) {
    val glyph = when (meal) {
        Meal.BREAKFAST -> "🌅"
        Meal.LUNCH -> "☀️"
        Meal.DINNER -> "🌙"
    }
    Box(Modifier.size(46.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
        Text(glyph, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun MealPlanStatus(status: ContentStatus, onRetry: () -> Unit) {
    if (status == ContentStatus.LOADING) {
        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    } else if (status == ContentStatus.ERROR) {
        Text(stringResource(R.string.planner_load_error), color = MaterialTheme.colorScheme.error)
        TextButton(onRetry) { Text(stringResource(R.string.action_retry)) }
    }
}

@Composable
internal fun slotLabel(slot: MealSlot) = stringResource(R.string.planner_slot_label, dateLabel(slot.date, "MMMd"), mealLabel(slot.meal))

@Composable
private fun mealLabel(meal: Meal) = stringResource(when (meal) {
    Meal.BREAKFAST -> R.string.planner_breakfast
    Meal.LUNCH -> R.string.planner_lunch
    Meal.DINNER -> R.string.planner_dinner
})

@Composable
private fun weekLabel(date: LocalDate): String {
    val start = weekStart(date)
    val end = start.plusDays(6)
    return stringResource(R.string.planner_week_range, dateLabel(start, if (start.year == end.year) "MMMd" else "yMMMd"),
        dateLabel(end, "yMMMd"))
}

@Composable
private fun dateLabel(date: LocalDate, skeleton: String): String {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale, skeleton) { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale) }
    return date.format(formatter)
}
