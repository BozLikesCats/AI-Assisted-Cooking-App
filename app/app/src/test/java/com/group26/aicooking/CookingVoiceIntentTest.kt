package com.group26.aicooking

import com.group26.aicooking.voice.*
import org.junit.Assert.*
import org.junit.Test

class CookingVoiceIntentTest {
    @Test fun everyPublishedAliasMatchesOnlyItsOwnIntent() {
        val aliases = mapOf(
            CookingVoiceIntent.NEXT to listOf("next", "next step", "go to the next step"),
            CookingVoiceIntent.PREVIOUS to listOf("previous step", "go back", "go to the previous step"),
            CookingVoiceIntent.COMPLETE to listOf("done", "I'm done", "I am done", "I have finished this step", "I have completed this step", "complete this step"),
            CookingVoiceIntent.REPEAT to listOf("repeat", "repeat this step", "repeat the current step", "read the current step"),
            CookingVoiceIntent.EXPLAIN to listOf("explain", "explain this step", "explain the current step"),
        )
        aliases.forEach { (intent, names) -> names.forEach { name ->
            assertEquals(name, intent, parseCookingVoiceIntent(name))
            assertEquals(name, intent, parseCookingVoiceIntent("  Please ${name.uppercase()} please! "))
        } }
        assertEquals(CookingVoiceIntent.COMPLETE, parseCookingVoiceIntent("“I’m   done.”"))
        assertEquals(CookingVoiceIntent.NEXT, parseCookingVoiceIntent("Next\nstep."))
    }

    @Test fun questionsNegationsCompoundsAndTimerCommandsAreNotStepCommands() {
        listOf("What should I do next?", "Is this step done?", "Don't go to the next step",
            "next step and previous step", "next step yes", "repeat everything", "start timer",
            "finish cooking", "go to step 3", "please please next", "").forEach {
            assertNull(it, parseCookingVoiceIntent(it))
        }
    }

    @Test fun confirmationVocabularyIsRestrictedToConfirmationRounds() {
        listOf("yes", "confirm", "yes confirm", "yes continue").forEach {
            assertNull(parseCookingVoiceIntent(it))
            assertEquals(CookingVoiceIntent.CONFIRM, parseCookingVoiceIntent("Please $it please!", true))
        }
        listOf("no", "cancel", "no cancel").forEach {
            assertNull(parseCookingVoiceIntent(it))
            assertEquals(CookingVoiceIntent.CANCEL, parseCookingVoiceIntent(it, true))
        }
        listOf("not yes", "yes no", "next step", "explain", "yes and next step", "maybe", "").forEach {
            assertNull(it, parseCookingVoiceIntent(it, true))
        }
    }
}
