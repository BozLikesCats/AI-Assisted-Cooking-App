package com.group26.aicooking

import com.group26.aicooking.domain.usecase.CookingControlCommand
import com.group26.aicooking.domain.usecase.parseCookingControlCommand
import org.junit.Assert.*
import org.junit.Test

class CookingControlCommandTest {
    @Test fun explicitStartAndResumeCommands() {
        assertEquals(CookingControlCommand.StartTimer(300), parseCookingControlCommand("start a 5 minute timer"))
        assertEquals(CookingControlCommand.StartTimer(1800), parseCookingControlCommand("Start a 30-minute timer for me"))
        assertEquals(CookingControlCommand.StartTimer(null), parseCookingControlCommand("start the timer"))
        assertEquals(CookingControlCommand.ResumeTimer, parseCookingControlCommand("resume the timer"))
        assertEquals(CookingControlCommand.ResumeTimer, parseCookingControlCommand("continue the countdown"))
        assertEquals(CookingControlCommand.StartTimer(300), parseCookingControlCommand("okay can you help me start a 5-minute timer?"))
        assertEquals(CookingControlCommand.StartTimer(null), parseCookingControlCommand("can you start that timer for me?"))
        assertEquals(CookingControlCommand.CancelTimer, parseCookingControlCommand("can you cancel the timer?"))
        assertEquals(CookingControlCommand.PauseTimer, parseCookingControlCommand("pause the timer"))
        assertEquals(CookingControlCommand.NextStep, parseCookingControlCommand("go to the next step"))
    }

    @Test fun ambiguousOrUnsafeCommandsStayWithTheAssistant() {
        listOf("don't start a timer", "can you start a timer?", "if I start a timer", "start a 5 hour timer",
            "resume the timer tomorrow", "I said start a 5 minute timer").forEach {
            assertNull(it, parseCookingControlCommand(it))
        }
    }
}
