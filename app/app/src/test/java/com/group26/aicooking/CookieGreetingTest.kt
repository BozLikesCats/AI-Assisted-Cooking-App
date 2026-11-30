package com.group26.aicooking

import com.group26.aicooking.voice.CookieGreetingPeriod
import com.group26.aicooking.voice.CookieGreetingSelector
import com.group26.aicooking.voice.cookieGreetingPeriod
import java.time.LocalTime
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class CookieGreetingTest {
    @Test fun timeWindowsCoverEveryMinuteOfTheDay() {
        val windows = listOf(0..359, 360..599, 600..899, 900..1019, 1020..1259, 1260..1439)
        CookieGreetingPeriod.entries.zip(windows).forEach { (period, minutes) ->
            minutes.forEach { minute ->
                assertEquals(period, cookieGreetingPeriod(LocalTime.of(minute / 60, minute % 60)))
            }
        }
    }

    @Test fun eachPeriodRandomizesFiveDistinctGreetingsWithoutImmediateRepeats() {
        val selector = CookieGreetingSelector(Random(26))
        val hours = listOf(2, 8, 12, 16, 19, 22)
        CookieGreetingPeriod.entries.zip(hours).forEach { (period, hour) ->
            assertEquals(5, period.greetings.distinct().size)
            val choices = List(100) { selector.next(LocalTime.of(hour, 0)) }
            assertTrue(choices.all { it in period.greetings })
            assertTrue(choices.zipWithNext().all { (first, second) -> first != second })
            assertEquals(period.greetings.toSet(), choices.toSet())
        }
    }
}
