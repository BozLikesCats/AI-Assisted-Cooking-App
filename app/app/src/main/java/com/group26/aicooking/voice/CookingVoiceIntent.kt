package com.group26.aicooking.voice

import java.util.Locale

enum class CookingVoiceIntent { NEXT, PREVIOUS, COMPLETE, REPEAT, EXPLAIN, CONFIRM, CANCEL }

/** 完整口令匹配；疑问句、否定句和复合句继续交给原有问答流程。 */
fun parseCookingVoiceIntent(text: String, confirmation: Boolean = false): CookingVoiceIntent? {
    fun String.trimPunctuation() = trim { !it.isLetterOrDigit() }
    var normalized = text.replace('’', '\'').replace('‘', '\'').lowercase(Locale.ROOT)
        .trimPunctuation().replace(Regex("\\s+"), " ")
    normalized = normalized.removePrefix("please ").removeSuffix(" please").trimPunctuation()
    return if (confirmation) when (normalized) {
        "yes", "confirm", "yes confirm", "yes continue" -> CookingVoiceIntent.CONFIRM
        "no", "cancel", "no cancel" -> CookingVoiceIntent.CANCEL
        else -> null
    } else when (normalized) {
        "next", "next step", "go to the next step" -> CookingVoiceIntent.NEXT
        "previous step", "go back", "go to the previous step" -> CookingVoiceIntent.PREVIOUS
        "done", "i'm done", "i am done", "i have finished this step", "i have completed this step",
        "complete this step" -> CookingVoiceIntent.COMPLETE
        "repeat", "repeat this step", "repeat the current step", "read the current step" -> CookingVoiceIntent.REPEAT
        "explain", "explain this step", "explain the current step" -> CookingVoiceIntent.EXPLAIN
        else -> null
    }
}
