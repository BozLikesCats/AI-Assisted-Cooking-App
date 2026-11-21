package com.group26.aicooking.domain.usecase

import java.util.Locale

sealed interface CookingControlCommand {
    data class StartTimer(val durationSeconds: Int?) : CookingControlCommand
    data object PauseTimer : CookingControlCommand
    data object ResumeTimer : CookingControlCommand
    data object CancelTimer : CookingControlCommand
    data object NextStep : CookingControlCommand
}

fun parseCookingControlCommand(input: String): CookingControlCommand? {
    val text = input.trim().lowercase(Locale.ROOT).trimEnd('.', '!', '?', '。', '！', '？')
        .removePrefix("okay ").removePrefix("ok ")
    val request = "(?:(?:please|can you|could you|would you|can you help me) )?"
    if (text.matches(Regex("$request(?:resume|continue) (?:the |my )?(?:timer|countdown)(?: please| for me)?")))
        return CookingControlCommand.ResumeTimer
    if (text.matches(Regex("${request}pause (?:the |my )?(?:timer|countdown)(?: please| for me)?")))
        return CookingControlCommand.PauseTimer
    if (text.matches(Regex("${request}(?:cancel|stop) (?:the |my )?(?:timer|countdown)(?: please| for me)?")))
        return CookingControlCommand.CancelTimer
    if (text.matches(Regex("${request}(?:go to |move to |jump to )?(?:the )?next step(?: please| for me)?")))
        return CookingControlCommand.NextStep
    if (text.matches(Regex("${request}start (?:the |that |my )?timer(?: please| for me)?")))
        return CookingControlCommand.StartTimer(null)
    val match = Regex("${request}start (?:a |the )?(\\d{1,4}|five|ten|thirty)(?:-| )(second|minute|hour)s? timer(?: please| for me)?")
        .matchEntire(text) ?: return null
    val amount = when (match.groupValues[1]) {
        "five" -> 5; "ten" -> 10; "thirty" -> 30
        else -> match.groupValues[1].toIntOrNull() ?: return null
    }
    val factor = when (match.groupValues[2]) { "second" -> 1; "minute" -> 60; else -> 3600 }
    val seconds = amount * factor
    return if (seconds in 1..14_400) CookingControlCommand.StartTimer(seconds) else null
}
