package com.group26.aicooking.ui.recipe

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.group26.aicooking.R
import com.group26.aicooking.data.remote.themealdb.IngredientImageSize
import com.group26.aicooking.data.remote.themealdb.ingredientImageUrl
import com.group26.aicooking.domain.model.Ingredient
import com.group26.aicooking.domain.usecase.IngredientNameMatcher
import com.group26.aicooking.ui.components.catalogLabel

@Composable
internal fun CoverIngredientPreview(ingredients: List<Ingredient>, useCatalogImages: Boolean, expanded: Boolean, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(R.string.browse_ingredient_preview)
    val expansion = stringResource(if (expanded) R.string.detail_expanded else R.string.detail_collapsed)
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "Ingredient preview chevron")
    val names = ingredients.map { ingredientLabel(it) }
    Surface(onToggle, Modifier.widthIn(max = 184.dp).fillMaxWidth().heightIn(min = 48.dp)
        .testTag("browse-ingredient-preview").semantics {
            contentDescription = label
            stateDescription = expansion
            role = Role.Button
        }, shape = RoundedCornerShape(14.dp), color = colors.surfaceContainer,
        contentColor = colors.onPrimaryContainer, border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(horizontal = 9.dp, vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy((-5).dp)) {
                    ingredients.forEachIndexed { index, ingredient ->
                        IngredientSticker(ingredient, names[index], useCatalogImages)
                    }
                }
                Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(17.dp).rotate(rotation), tint = colors.tertiary)
            }
            Text(names.joinToString(" · "), style = MaterialTheme.typography.labelSmall, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun CoverIngredientAmounts(ingredients: List<Ingredient>, visible: Boolean) {
    val colors = MaterialTheme.colorScheme
    AnimatedVisibility(visible, enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()) {
        Surface(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp).testTag("browse-ingredient-amounts"),
            shape = RoundedCornerShape(14.dp), color = colors.surfaceContainerLow,
            border = BorderStroke(1.dp, colors.outlineVariant)) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ingredients.forEach { ingredient ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(ingredientLabel(ingredient), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium)
                        val amount = catalogLabel(ingredient.amount.trim()).ifBlank { stringResource(R.string.shopping_amount_unspecified) }
                        Text(amount, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant, textAlign = TextAlign.End)
                    }
                }
            }
        }
    }
}

@Composable
private fun ingredientLabel(ingredient: Ingredient): String = catalogLabel(ingredient.name.trim()).replaceFirstChar { it.uppercase() }

@Composable
private fun IngredientSticker(ingredient: Ingredient, name: String, useCatalogImages: Boolean) {
    val colors = MaterialTheme.colorScheme
    val imageUrl = ingredient.imageUrl?.takeIf { it.isNotBlank() }
        ?: if (useCatalogImages) ingredientImageUrl(ingredient.name, IngredientImageSize.SMALL) else null
    var imageLoaded by remember(imageUrl) { mutableStateOf(false) }
    Surface(Modifier.size(26.dp), shape = CircleShape, color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.surface)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (!imageLoaded) Text(localIngredientStickers[IngredientNameMatcher.canonicalKey(ingredient.name)]
                ?: name.take(1), Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge, color = colors.tertiary)
            if (imageUrl != null) AsyncImage(model = imageUrl, contentDescription = null,
                modifier = Modifier.matchParentSize().padding(3.dp), contentScale = ContentScale.Fit,
                onSuccess = { imageLoaded = true }, onError = { imageLoaded = false })
        }
    }
}

private val localIngredientStickers = mapOf(
    "egg" to "🥚", "spinach" to "🥬", "bread" to "🍞", "tomato" to "🍅", "onion" to "🧅",
    "garlic" to "🧄", "lemon" to "🍋", "carrot" to "🥕", "potato" to "🥔", "mushroom" to "🍄",
)
