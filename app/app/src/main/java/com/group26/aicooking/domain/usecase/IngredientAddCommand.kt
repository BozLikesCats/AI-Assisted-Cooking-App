package com.group26.aicooking.domain.usecase

internal fun matchesIngredientLanguage(text: String, language: String): Boolean {
    val chinese = text.any { it in '\u3400'..'\u9fff' }
    val english = text.any { it in 'A'..'Z' || it in 'a'..'z' }
    return if (language == "zh-CN") chinese && !english else english && !chinese
}

/** Only complete, affirmative add commands can bypass proposal confirmation. */
internal fun matchesIngredientAddCommand(text: String, ingredients: List<String>, language: String): Boolean {
    if (ingredients.isEmpty() || !matchesIngredientLanguage(text, language)) return false
    val chinese = language == "zh-CN"
    if (Regex(if (chinese) "不要|别|不加|不放|不含|除了|没有" else "\\b(no|not|without|except|avoid|don['’]t)\\b",
            RegexOption.IGNORE_CASE).containsMatchIn(text)) return false
    val pattern = if (chinese) "^(?:请)?(?:添加|加入|加上)(.+?)(?:到原料清单)?[。！]?$"
        else "^(?:please\\s+)?add\\s+(.+?)(?:\\s+to (?:my |the )?(?:ingredient )?list)?[.!]?$"
    val match = Regex(pattern, RegexOption.IGNORE_CASE).matchEntire(text.trim()) ?: return false
    val separator = if (chinese) "[、，,]|和|及" else ",|\\band\\b"
    fun key(value: String) = if (chinese) value.trim() else IngredientNameMatcher.canonicalKey(value)
    val requested = match.groupValues[1].split(Regex(separator, RegexOption.IGNORE_CASE)).map(::key).filter(String::isNotBlank)
    return requested.size == ingredients.size && requested.toSet() == ingredients.map(::key).toSet()
}
