package com.group26.aicooking.domain.model

import java.math.BigDecimal
import java.math.BigInteger
import java.util.Locale

/** Sum only explicit quantities with known units; keep instructions and ambiguous measures intact. */
fun shoppingAmountSummary(amounts: List<String>): String {
    if (amounts.size == 1) return amounts.single().ifBlank { "Amount not specified" }
    val totals = linkedMapOf<String, Quantity>()
    val other = mutableListOf<String>()
    amounts.forEach { raw ->
        val parsed = parseShoppingAmount(raw)
        if (parsed == null) other += raw.ifBlank { "Amount not specified" }
        else {
            val (unit, quantity) = parsed
            totals[unit] = totals[unit]?.plus(quantity) ?: quantity
        }
    }
    val numeric = totals.map { (unit, value) -> "${value.label()} $unit".trim() }.joinToString(" + ")
    return (listOf(numeric).filter { it.isNotEmpty() } + other).joinToString("; ")
}

// Exact fractions avoid turning 1/3 + 2/3 into an approximate shopping quantity.
private data class Quantity(val numerator: BigInteger, val denominator: BigInteger = BigInteger.ONE) {
    operator fun plus(other: Quantity) = Quantity(numerator * other.denominator + other.numerator * denominator,
        denominator * other.denominator).reduced()
    fun scaled(factor: Int) = Quantity(numerator * factor.toBigInteger(), denominator).reduced()
    private fun reduced(): Quantity {
        val divisor = numerator.gcd(denominator)
        return Quantity(numerator / divisor, denominator / divisor)
    }
    fun label(): String {
        val reduced = reduced()
        return try {
            BigDecimal(reduced.numerator).divide(BigDecimal(reduced.denominator)).stripTrailingZeros().toPlainString()
        } catch (_: ArithmeticException) {
            val (whole, remainder) = reduced.numerator.divideAndRemainder(reduced.denominator)
            "${if (whole.signum() == 0) "" else "$whole "}$remainder/${reduced.denominator}"
        }
    }
}

private val unicodeFractions = mapOf('¼' to "1/4", '½' to "1/2", '¾' to "3/4", '⅓' to "1/3", '⅔' to "2/3",
    '⅛' to "1/8", '⅜' to "3/8", '⅝' to "5/8", '⅞' to "7/8")
private val shoppingMeasure = Regex("((?:\\d+[ -]+)?\\d+\\s*/\\s*\\d+|\\d+(?:\\.\\d+)?|\\.\\d+)\\s*([a-z. ]*)")
private val shoppingUnits = buildMap {
    fun unit(label: String, vararg aliases: String, factor: Int = 1) {
        (listOf(label) + aliases).forEach { put(it, label to factor) }
    }
    unit("")
    unit("g", "gram", "grams")
    listOf("kg", "kilogram", "kilograms").forEach { put(it, "g" to 1000) }
    unit("ml", "milliliter", "milliliters", "millilitre", "millilitres")
    listOf("l", "liter", "liters", "litre", "litres").forEach { put(it, "ml" to 1000) }
    unit("tsp", "tsps", "teaspoon", "teaspoons")
    unit("tbsp", "tbs", "tbls", "tblsp", "tablespoon", "tablespoons")
    unit("cup", "cups")
    unit("lb", "lbs", "pound", "pounds")
    unit("oz", "ounce", "ounces")
    unit("clove", "cloves")
    unit("piece", "pieces")
    unit("slice", "slices")
    unit("sprig", "sprigs")
    unit("pinch", "pinches")
    unit("handful", "handfuls")
    unit("small"); unit("medium"); unit("large")
    // Pack sizes vary, so cans/tins/packets and annotated quantities stay as source text.
}

private fun parseShoppingAmount(raw: String): Pair<String, Quantity>? {
    val text = buildString {
        raw.lowercase(Locale.ROOT).forEach { append(unicodeFractions[it]?.let { fraction -> " $fraction" } ?: it.toString()) }
    }.trim().replace(Regex("\\s+"), " ")
    val match = shoppingMeasure.matchEntire(text) ?: return null
    val (unit, factor) = shoppingUnits[match.groupValues[2].trim().removeSuffix(".")] ?: return null
    val number = match.groupValues[1]
    val quantity = if ('/' in number) {
        val parts = number.split('/')
        val denominator = parts[1].trim().toBigInteger()
        if (denominator.signum() == 0) return null
        val left = parts[0].trim().split(Regex("[ -]+"))
        val whole = if (left.size == 2) left[0].toBigInteger() else BigInteger.ZERO
        Quantity(whole * denominator + left.last().toBigInteger(), denominator)
    } else {
        val decimal = number.toBigDecimal()
        Quantity(decimal.unscaledValue(), BigInteger.TEN.pow(decimal.scale()))
    }
    return unit to quantity.scaled(factor)
}
