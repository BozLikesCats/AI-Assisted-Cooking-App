package com.group26.aicooking.ui.whatcanicook

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.group26.aicooking.R
import com.group26.aicooking.data.remote.themealdb.CatalogTranslations
import com.group26.aicooking.domain.model.PreferenceOptions
import com.group26.aicooking.domain.model.UserPreferences
import com.group26.aicooking.ui.components.appLabel
import com.group26.aicooking.ui.components.catalogLabel

internal enum class PantryFilterGroup(@StringRes val title: Int, val options: List<String>) {
    CUISINES(R.string.preferences_cuisines, PreferenceOptions.cuisines),
    TIME(R.string.preferences_cooking_time, PreferenceOptions.times.drop(1)),
    DIFFICULTY(R.string.detail_difficulty, PreferenceOptions.difficulties),
    FLAVORS(R.string.preferences_flavors, PreferenceOptions.flavors),
    DIET(R.string.preferences_dietary, PreferenceOptions.diets);

    fun selectedValues(preferences: UserPreferences): Set<String> = when (this) {
        CUISINES -> preferences.cuisines
        TIME -> setOf(preferences.time).intersect(options.toSet())
        DIFFICULTY -> preferences.difficulties
        FLAVORS -> preferences.flavors
        DIET -> preferences.diets
    }

    fun withSelection(filters: PantryFilters, values: Set<String>): PantryFilters = when (this) {
        CUISINES -> filters.copy(cuisines = values)
        TIME -> filters.copy(time = values.singleOrNull() ?: PreferenceOptions.ANY_TIME)
        DIFFICULTY -> filters.copy(difficulties = values)
        FLAVORS -> filters.copy(flavors = values)
        DIET -> filters.copy(diets = values)
    }
}

@Composable
internal fun PantryFilterOptions(group: PantryFilterGroup, selection: Set<String>, onSelection: (Set<String>) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val singleChoice = group == PantryFilterGroup.TIME
    val searchable = group == PantryFilterGroup.CUISINES
    val search = query.trim()
    val visibleOptions = group.options.filter { !searchable ||
        it.contains(search, ignoreCase = true) || CatalogTranslations.label(it).contains(search, ignoreCase = true) }

    Column(Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (searchable) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().testTag("pantry-cuisine-search"),
                label = { Text(stringResource(R.string.preferences_search_cuisines)) },
                singleLine = true, shape = RoundedCornerShape(14.dp),
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = if (query.isNotEmpty()) { {
                    IconButton({ query = "" }) { Icon(Icons.Default.Close, stringResource(R.string.ingredients_clear_search)) }
                } } else null)
        }
        LazyColumn(
            Modifier.weight(1f, fill = false).testTag("pantry-filter-options")
                .then(if (singleChoice) Modifier.selectableGroup() else Modifier),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item(key = "any") {
                PantryOption(stringResource(R.string.pantry_filter_any), selection.isEmpty(), singleChoice,
                    Modifier.testTag("pantry-option-any")) { onSelection(emptySet()) }
            }
            items(visibleOptions, key = { it }) { option ->
                val checked = option in selection
                PantryOption(pantryOptionLabel(group, option), checked, singleChoice, Modifier.testTag("pantry-option-$option")) {
                    onSelection(when {
                        singleChoice -> setOf(option)
                        checked -> selection - option
                        else -> selection + option
                    })
                }
            }
            if (visibleOptions.isEmpty()) item {
                Text(stringResource(R.string.pantry_no_cuisine_match), Modifier.padding(10.dp),
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
internal fun pantryOptionLabel(group: PantryFilterGroup, option: String): String =
    if (group == PantryFilterGroup.CUISINES) catalogLabel(option) else appLabel(option)

@Composable
internal fun PantryFilterIcon(group: PantryFilterGroup) {
    val size = Modifier.size(19.dp)
    when (group) {
        PantryFilterGroup.CUISINES -> Icon(painterResource(R.drawable.ic_cover_cuisine), null, size)
        PantryFilterGroup.TIME -> Icon(painterResource(R.drawable.ic_cover_time), null, size)
        PantryFilterGroup.DIFFICULTY -> Icon(Icons.AutoMirrored.Filled.List, null, size)
        PantryFilterGroup.FLAVORS -> Icon(Icons.Default.Star, null, size)
        PantryFilterGroup.DIET -> Icon(Icons.Default.FavoriteBorder, null, size)
    }
}

@Composable
internal fun PantryFieldRow(title: String, summary: String, modifier: Modifier, onClick: () -> Unit, icon: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val selected = summary.isNotEmpty()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val elevation by animateDpAsState(if (pressed) 0.dp else 2.dp, label = "Pantry field elevation")
    val scale by animateFloatAsState(if (pressed) 0.985f else 1f, label = "Pantry field press")
    val accent by animateColorAsState(
        if (selected) colors.primaryContainer else colors.surfaceContainerHigh, label = "Pantry filter icon",
    )
    val outline by animateColorAsState(if (selected) colors.primary else colors.outlineVariant, label = "Pantry field outline")
    Surface(onClick, modifier.fillMaxWidth().graphicsLayer { scaleX = scale; scaleY = scale },
        shape = RoundedCornerShape(16.dp), color = colors.surface,
        border = BorderStroke(1.dp, outline), shadowElevation = elevation, interactionSource = interaction) {
        Row(Modifier.heightIn(min = 54.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = RoundedCornerShape(11.dp), color = accent,
                contentColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant) {
                Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) { icon() }
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelLarge)
                AnimatedContent(summary, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(100)) },
                    label = "Pantry field selection") { value ->
                    if (value.isNotEmpty()) {
                        Text(value, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(20.dp), tint = colors.primary)
        }
    }
}

@Composable
private fun PantryOption(label: String, checked: Boolean, singleChoice: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tint by animateColorAsState(if (checked) colors.primaryContainer else colors.surface, label = "Pantry option")
    val selection = if (singleChoice) Modifier.selectable(checked, role = Role.RadioButton, onClick = onClick)
        else Modifier.toggleable(checked, role = Role.Checkbox, onValueChange = { onClick() })
    Surface(modifier.fillMaxWidth().heightIn(min = 48.dp).then(selection), shape = RoundedCornerShape(12.dp),
        color = tint, contentColor = if (checked) colors.onPrimaryContainer else colors.onSurface,
        border = BorderStroke(1.dp, if (checked) colors.primary else colors.outlineVariant)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            if (checked) Icon(Icons.Default.Check, null, Modifier.size(18.dp))
        }
    }
}
