package com.group26.aicooking.voice

import com.group26.aicooking.R
import java.time.LocalTime
import kotlin.random.Random

enum class CookieGreetingPeriod(val greetings: List<Int>) {
    EARLY_MORNING(listOf(R.string.cookie_early_1, R.string.cookie_early_2, R.string.cookie_early_3,
        R.string.cookie_early_4, R.string.cookie_early_5)),
    BREAKFAST(listOf(R.string.cookie_breakfast_1, R.string.cookie_breakfast_2, R.string.cookie_breakfast_3,
        R.string.cookie_breakfast_4, R.string.cookie_breakfast_5)),
    LUNCH(listOf(R.string.cookie_lunch_1, R.string.cookie_lunch_2, R.string.cookie_lunch_3,
        R.string.cookie_lunch_4, R.string.cookie_lunch_5)),
    AFTERNOON(listOf(R.string.cookie_afternoon_1, R.string.cookie_afternoon_2, R.string.cookie_afternoon_3,
        R.string.cookie_afternoon_4, R.string.cookie_afternoon_5)),
    DINNER(listOf(R.string.cookie_dinner_1, R.string.cookie_dinner_2, R.string.cookie_dinner_3,
        R.string.cookie_dinner_4, R.string.cookie_dinner_5)),
    EVENING(listOf(R.string.cookie_evening_1, R.string.cookie_evening_2, R.string.cookie_evening_3,
        R.string.cookie_evening_4, R.string.cookie_evening_5)),
}

// These boundaries follow the existing startup recommendation time windows.
fun cookieGreetingPeriod(time: LocalTime): CookieGreetingPeriod = when (time.hour) {
    in 0..5 -> CookieGreetingPeriod.EARLY_MORNING
    in 6..9 -> CookieGreetingPeriod.BREAKFAST
    in 10..14 -> CookieGreetingPeriod.LUNCH
    in 15..16 -> CookieGreetingPeriod.AFTERNOON
    in 17..20 -> CookieGreetingPeriod.DINNER
    else -> CookieGreetingPeriod.EVENING
}

/** Shared by assistant entries. Resource IDs keep the same choice across UI language changes. */
class CookieGreetingSelector(private val random: Random = Random.Default) {
    private val previous = mutableMapOf<CookieGreetingPeriod, Int>()

    fun next(time: LocalTime): Int {
        val period = cookieGreetingPeriod(time)
        val selected = period.greetings.filterNot { it == previous[period] }.random(random)
        previous[period] = selected
        return selected
    }
}
