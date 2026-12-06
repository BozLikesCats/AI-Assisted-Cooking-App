package com.group26.aicooking.ui.review

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.group26.aicooking.R
import com.group26.aicooking.domain.usecase.IngredientNameMatcher
import com.group26.aicooking.ui.components.appLabel
import com.group26.aicooking.ui.components.catalogLabel
import com.group26.aicooking.ui.components.chineseUi
import com.group26.aicooking.ui.prototype.PrototypeRecipe

private val reviewPaper = Color(0xFFFFFEFA)
private val reviewInk = Color(0xFF433C31)
private val reviewMuted = Color(0xFF6B6356)
private val reviewAccent = Color(0xFF806B48)
private val reviewCream = Color(0xFFFBF2DC)
private val reviewSoft = Color(0xFFFAF7EF)
private val reviewBorder = Color(0xFFEEE7D9)

private enum class CheckSection(val title: Int, val count: Int) {
    INGREDIENTS(R.string.draft_review_ingredients, R.plurals.draft_review_ingredient_count),
    OTHER(R.string.draft_review_other, R.plurals.draft_review_other_count),
    TIMING(R.string.draft_review_timing, R.plurals.draft_review_timing_count),
}

private data class DraftCheck(val text: String, val ingredient: String? = null)

private val timingNote = Regex(
    """\b(?:timers?|timing|durations?|start(?:ing)? conditions?)\b|\d\s*(?:seconds?|minutes?|hours?)\b|计时|时长|起始条件|启动条件|\d\s*(?:秒|分钟|小时)""",
    RegexOption.IGNORE_CASE,
)

private val ingredientNote = Regex(
    """\b(?:ingredients?|quantit(?:y|ies))\b|\d\s*(?:g|grams?|kg|ml|cups?|tsp|tbsp)\b|食材|配料|用量""",
    RegexOption.IGNORE_CASE,
)

private fun PrototypeRecipe.draftChecks(chinese: Boolean): Map<CheckSection, List<DraftCheck>> {
    val names = recipe.ingredients.mapNotNull { ingredient ->
        val key = IngredientNameMatcher.canonicalKey(ingredient.name)
        key.takeIf { it.isNotEmpty() }?.let { " $it " to ingredient.name }
    }
    return preparationChecks.orEmpty().mapIndexedNotNull { index, original ->
        val text = if (chinese) preparationChecksZh?.getOrNull(index) ?: original else original
        if (text.isBlank()) return@mapIndexedNotNull null
        val searchable = "$original\n$text"
        val words = " ${IngredientNameMatcher.canonicalKey(original)} "
        val ingredient = names.firstOrNull { (key, _) -> words.contains(key) }?.second
        when {
            timingNote.containsMatchIn(searchable) -> CheckSection.TIMING to DraftCheck(text)
            ingredient != null || ingredientNote.containsMatchIn(searchable) -> CheckSection.INGREDIENTS to DraftCheck(text, ingredient)
            else -> CheckSection.OTHER to DraftCheck(text)
        }
    }.groupBy({ it.first }, { it.second })
}

@Composable
internal fun DraftReviewCard(candidate: PrototypeRecipe) {
    val chinese = chineseUi()
    val isOrganizedDraft = candidate.preparationChecks != null
    val fallback = if (chinese) candidate.preparationChecksZh?.joinToString("\n") ?: candidate.preparationNotice
    else candidate.preparationNotice
    if (!isOrganizedDraft && fallback.isNullOrBlank()) return

    val checks = remember(candidate, chinese) { candidate.draftChecks(chinese) }
    val counts = CheckSection.entries.mapNotNull { section ->
        val count = checks[section]?.size ?: 0
        if (count > 0) pluralStringResource(section.count, count, count) else null
    }.joinToString(" · ")
    var expanded by rememberSaveable(candidate.preparationId) { mutableStateOf(false) }
    val expansion = stringResource(if (expanded) R.string.detail_expanded else R.string.detail_collapsed)
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "Draft review chevron")
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(topStart = 8.dp, topEnd = 20.dp,
        bottomEnd = 20.dp, bottomStart = 20.dp), color = reviewPaper, contentColor = reviewInk,
        border = BorderStroke(1.dp, reviewBorder), shadowElevation = 1.dp) {
        Column {
            Row(Modifier.fillMaxWidth().testTag("draft-review-toggle").semantics { stateDescription = expansion }
                .clickable(role = Role.Button) { expanded = !expanded }.padding(horizontal = 15.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).background(reviewCream, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.List, null, Modifier.size(19.dp), tint = reviewAccent)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(stringResource(R.string.draft_review_title), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif, fontSize = 18.sp))
                    if (counts.isNotEmpty()) Text(counts, style = MaterialTheme.typography.labelMedium, color = reviewMuted)
                }
                Box(Modifier.size(32.dp).background(if (expanded) reviewCream else reviewSoft, CircleShape),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp).rotate(rotation), tint = reviewAccent)
                }
            }
            AnimatedVisibility(expanded, enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()) {
                Column(Modifier.fillMaxWidth().testTag("draft-review-content")) {
                    HorizontalDivider(color = reviewBorder)
                    Column(Modifier.padding(start = 15.dp, top = 12.dp, end = 15.dp, bottom = 15.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (isOrganizedDraft) {
                            val source = appLabel(candidate.preparationLabel)
                            Text("$source · ${stringResource(R.string.language_review_organized)}",
                                style = MaterialTheme.typography.labelMedium, color = reviewMuted)
                            CheckSection.entries.forEach { section ->
                                checks[section]?.let { DraftReviewSection(section, it) }
                            }
                            if (checks[CheckSection.TIMING].isNullOrEmpty()) {
                                Text(stringResource(R.string.draft_review_timer_inactive),
                                    style = MaterialTheme.typography.labelMedium, color = reviewMuted)
                            }
                        } else if (fallback != null) {
                            Text(fallback, style = MaterialTheme.typography.bodyMedium, color = reviewMuted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DraftReviewSection(section: CheckSection, checks: List<DraftCheck>) {
    val timing = section == CheckSection.TIMING
    val modifier = if (timing) Modifier.background(reviewSoft, RoundedCornerShape(12.dp)).padding(12.dp) else Modifier
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            if (timing) Icon(painterResource(R.drawable.ic_cover_time), null, Modifier.size(15.dp), tint = reviewAccent)
            Text(stringResource(section.title), Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.labelLarge, color = reviewAccent)
            if (timing) Text(stringResource(R.string.draft_review_timer_inactive),
                style = MaterialTheme.typography.labelSmall, color = reviewMuted)
        }
        checks.forEachIndexed { index, check ->
            if (index > 0) HorizontalDivider(color = reviewBorder)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                check.ingredient?.let { name ->
                    Text(catalogLabel(name), Modifier.weight(.27f), style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold)
                }
                Text(remember(check.text) { organizedStepInstruction(check.text) }, Modifier.weight(.73f),
                    style = MaterialTheme.typography.bodyMedium, color = reviewMuted)
            }
        }
    }
}
