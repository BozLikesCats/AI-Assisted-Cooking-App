package com.group26.aicooking

import com.group26.aicooking.voice.VoiceLanguage
import com.group26.aicooking.voice.recognitionText
import org.junit.Assert.*
import org.junit.Test

class VoiceRecognitionTest {
    @Test fun selectsTheFirstNonblankResultInTheAppLanguageWithoutTruncatingIt() {
        assertEquals("我有番茄和鸡蛋，请帮我想一道菜。", VoiceLanguage.MANDARIN.recognitionText(
            listOf(" ", "tomato and eggs", "  我有番茄和鸡蛋，请帮我想一道菜。  ", "另一种结果")))
        assertEquals("I have tomatoes and eggs. What can I cook?", VoiceLanguage.ENGLISH.recognitionText(
            listOf("", "番茄和鸡蛋", " I have tomatoes and eggs. What can I cook? ")))
    }

    @Test fun missingAndWrongLanguageResultsCannotBeSent() {
        for (language in VoiceLanguage.entries) {
            assertNull(language.recognitionText(null))
            assertNull(language.recognitionText(listOf("", " ", "…")))
            assertNull(language.recognitionText(listOf("番茄 tomato")))
        }
        assertNull(VoiceLanguage.MANDARIN.recognitionText(listOf("tomato and eggs")))
        assertNull(VoiceLanguage.ENGLISH.recognitionText(listOf("番茄和鸡蛋")))
    }

    @Test fun numericAnswersRemainAvailableInBothLanguages() {
        for (language in VoiceLanguage.entries) assertEquals("2", language.recognitionText(listOf(" 2 ")))
    }
}
