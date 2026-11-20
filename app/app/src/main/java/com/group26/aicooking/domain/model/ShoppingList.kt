package com.group26.aicooking.domain.model

import com.group26.aicooking.domain.usecase.normalizeIngredientName
import java.util.UUID

@kotlinx.serialization.Serializable
data class ShoppingEntry(
    val id: String,
    val name: String,
    val amount: String,
    val recipeId: String? = null,
    val recipeTitle: String? = null,
    val originalName: String = name,
    val originalAmount: String = amount,
    val addedAt: Long = 0,
) {
    val key get() = normalizeIngredientName(name)
    val edited get() = name != originalName || amount != originalAmount
    val sourceLabel get() = recipeTitle ?: "Manual entry"
    val amountLabel get() = amount.ifBlank { "Amount not specified" }
}

data class ShoppingItem(val key: String, val purchased: Boolean, val addedAt: Long, val entries: List<ShoppingEntry>) {
    val name get() = entries.first().name
    val amountSummary get() = shoppingAmountSummary(entries.map { it.amount })
}

data class ShoppingSection(val id: String, val title: String, val items: List<ShoppingItem>)

/** An ingredient appears once: shared by distinct recipes, under its recipe, or in manual items. */
fun shoppingSections(items: List<ShoppingItem>): List<ShoppingSection> = items.groupBy { item ->
    val recipeIds = item.entries.mapNotNull { it.recipeId }.distinct()
    when (recipeIds.size) {
        0 -> "manual"
        1 -> "recipe:${recipeIds.single()}"
        else -> "shared"
    }
}.map { (id, rows) ->
    val title = when (id) {
        "shared" -> "Shared ingredients"
        "manual" -> "Manual items"
        else -> rows.first().entries.first { it.recipeId != null }.sourceLabel
    }
    ShoppingSection(id, title, rows)
}.sortedBy { when (it.id) { "shared" -> 0; "manual" -> 2; else -> 1 } }

/** IDs are based on the original row, before selection or user edits. */
fun shoppingEntries(recipe: Recipe, missingNames: List<String>? = null, ingredientIndices: Set<Int>? = null): List<ShoppingEntry> {
    val selected = missingNames?.map(::normalizeIngredientName)?.toSet()
    val occurrences = mutableMapOf<String, Int>()
    return recipe.ingredients.mapIndexedNotNull { index, ingredient ->
        val name = ingredient.name.trim().replace(Regex("\\s+"), " ")
        val key = normalizeIngredientName(name)
        if (key.isEmpty()) return@mapIndexedNotNull null
        val ordinal = occurrences.getOrDefault(key, 0)
        occurrences[key] = ordinal + 1
        if ((selected != null && key !in selected) || (ingredientIndices != null && index !in ingredientIndices)) return@mapIndexedNotNull null
        val id = if (recipe.id.startsWith("personal-")) "personal:${recipe.id}:${requireNotNull(ingredient.id)}"
            else "recipe:${recipe.id.length}:${recipe.id}:$key:$ordinal"
        ShoppingEntry(id, name, ingredient.amount.trim(), recipe.id, recipe.title)
    }
}

/** A saved requirement may have been renamed; its stable source ID takes precedence over its old name. */
fun shoppingItemFor(entry: ShoppingEntry, items: List<ShoppingItem>): ShoppingItem? =
    items.firstOrNull { group -> group.entries.any { it.id == entry.id &&
        (!entry.recipeId.orEmpty().startsWith("personal-") || it.originalName == entry.originalName && it.originalAmount == entry.originalAmount) } }
        ?: if (entry.recipeId.orEmpty().startsWith("personal-")) null else items.firstOrNull { it.key == entry.key }

sealed interface ShoppingChange {
    data class Add(val entries: List<ShoppingEntry>, val markToBuy: Boolean = false) : ShoppingChange
    data class ReplaceRecipeEntries(val recipeId: String, val entries: List<ShoppingEntry>, val replaceAll: Boolean) : ShoppingChange
    data class Edit(val id: String, val name: String, val amount: String) : ShoppingChange
    data class Purchased(val key: String, val value: Boolean) : ShoppingChange
    data class DeleteEntry(val id: String) : ShoppingChange
    data class DeleteGroup(val key: String) : ShoppingChange
    data object ClearPurchased : ShoppingChange
    data object ClearAll : ShoppingChange
}

fun manualShoppingEntry(name: String, amount: String) = ShoppingEntry("manual:${UUID.randomUUID()}", name, amount)

/** One reducer keeps the production and fixed repositories' rules identical. */
fun changeShoppingList(before: List<ShoppingItem>, change: ShoppingChange, now: Long): List<ShoppingItem> {
    val groups = before.associateBy { it.key }.toMutableMap()
    val entries = before.flatMap { it.entries }.associateBy { it.id }.toMutableMap()
    var sequence = maxOf(now, (before.maxOfOrNull { it.addedAt } ?: 0) + 1,
        (entries.values.maxOfOrNull { it.addedAt } ?: 0) + 1)
    fun put(entry: ShoppingEntry) {
        val cleaned = entry.copy(name = entry.name.trim().replace(Regex("\\s+"), " "), amount = entry.amount.trim())
        require(cleaned.name.isNotEmpty()) { "Enter an ingredient name." }
        entries[entry.id] = cleaned
        val group = groups[cleaned.key]
        groups[cleaned.key] = group?.copy(purchased = false) ?: ShoppingItem(cleaned.key, false, sequence++, emptyList())
    }
    when (change) {
        is ShoppingChange.ReplaceRecipeEntries -> {
            require(change.recipeId.startsWith("personal-") && change.entries.all { it.recipeId == change.recipeId })
            if (change.replaceAll) entries.values.removeAll { it.recipeId == change.recipeId }
            change.entries.forEach { entry ->
                val existing = entries[entry.id]
                if (existing == null) {
                    put(entry.copy(addedAt = sequence++))
                } else {
                    val updated = entry.copy(
                        name = if (existing.name == existing.originalName) entry.name else existing.name,
                        amount = if (existing.amount == existing.originalAmount) entry.amount else existing.amount,
                        addedAt = existing.addedAt,
                    )
                    if (updated != existing) put(updated)
                }
            }
        }
        is ShoppingChange.Add -> change.entries.forEach { entry ->
            val existing = entries[entry.id]
            if (existing == null) put(entry.copy(addedAt = sequence++))
            else if (change.markToBuy) groups[existing.key]?.let { groups[existing.key] = it.copy(purchased = false) }
        }
        is ShoppingChange.Edit -> {
            val old = checkNotNull(entries[change.id]) { "This item was deleted. Close the editor and try again." }
            val edited = old.copy(name = change.name.trim().replace(Regex("\\s+"), " "), amount = change.amount.trim())
            if (edited != old) put(edited)
        }
        is ShoppingChange.Purchased -> groups[change.key]?.let { groups[change.key] = it.copy(purchased = change.value) }
        is ShoppingChange.DeleteEntry -> entries.remove(change.id)
        is ShoppingChange.DeleteGroup -> entries.values.removeAll { it.key == change.key }
        ShoppingChange.ClearPurchased -> entries.values.removeAll { groups[it.key]?.purchased == true }
        ShoppingChange.ClearAll -> entries.clear()
    }
    return entries.values.groupBy { it.key }.map { (key, rows) ->
        checkNotNull(groups[key]).copy(entries = rows.sortedWith(compareBy<ShoppingEntry> { it.addedAt }.thenBy { it.id }))
    }.sortedWith(compareBy<ShoppingItem> { it.addedAt }.thenBy { it.key })
}

fun shoppingShareText(items: List<ShoppingItem>): String {
    val sections = shoppingSections(items.filterNot { it.purchased })
    if (sections.isEmpty()) return ""
    return sections.joinToString("\n\n", prefix = "Shopping list\n\n") { section ->
        section.title + "\n" + section.items.joinToString("\n") { item ->
            "${item.name} — ${item.amountSummary}\n" + item.entries.joinToString("\n") { "  ${it.sourceLabel} — ${it.amountLabel}" }
        }
    }
}
