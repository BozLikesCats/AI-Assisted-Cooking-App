package com.group26.aicooking

import com.group26.aicooking.voice.CookingVoiceIntent
import com.group26.aicooking.voice.parseCookingVoiceIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CookingVoiceIntentTest {
    @Test fun mandarinAndEnglishCommandsMatchCompleteUtterances() {
        val commands = mapOf(
            "下一步。" to CookingVoiceIntent.NEXT,
            "返回上一步" to CookingVoiceIntent.PREVIOUS,
            "完成这一步！" to CookingVoiceIntent.COMPLETE,
            "再读一遍" to CookingVoiceIntent.REPEAT,
            "解释这一步" to CookingVoiceIntent.EXPLAIN,
            "Please go to the next step." to CookingVoiceIntent.NEXT,
            "repeat this step" to CookingVoiceIntent.REPEAT,
        )
        commands.forEach { (text, intent) -> assertEquals(text, intent, parseCookingVoiceIntent(text)) }
    }

    @Test fun questionsNegationAndCompoundSentencesDoNotActAsCommands() {
        listOf("下一步？", "可以进入下一步吗？", "我还没做完", "不要进入下一步", "下一步，然后再读一遍").forEach {
            assertNull(it, parseCookingVoiceIntent(it))
        }
        assertNull(parseCookingVoiceIntent("确认？", confirmation = true))
        assertNull(parseCookingVoiceIntent("先别确认", confirmation = true))
        assertNull(parseCookingVoiceIntent("下一步", confirmation = true))
    }

    @Test fun confirmationWordsRequireAConfirmationRound() {
        assertNull(parseCookingVoiceIntent("确认"))
        assertNull(parseCookingVoiceIntent("取消"))
        assertEquals(CookingVoiceIntent.CONFIRM, parseCookingVoiceIntent("确认。", confirmation = true))
        assertEquals(CookingVoiceIntent.CANCEL, parseCookingVoiceIntent("取消！", confirmation = true))
        assertEquals(CookingVoiceIntent.CONFIRM, parseCookingVoiceIntent("yes", confirmation = true))
        assertEquals(CookingVoiceIntent.CANCEL, parseCookingVoiceIntent("no", confirmation = true))
    }
}
