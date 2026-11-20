package com.group26.aicooking

import com.group26.aicooking.voice.VoiceLanguage
import com.group26.aicooking.voice.VoiceUtterance
import com.group26.aicooking.voice.utterance
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceUtteranceTest {
    @Test fun translatedTextUsesTheSelectedVoice() {
        assertEquals(VoiceUtterance("搅拌两分钟。", VoiceLanguage.MANDARIN),
            VoiceLanguage.MANDARIN.utterance("Stir for two minutes.", "搅拌两分钟。"))
        assertEquals(VoiceUtterance("Stir for two minutes.", VoiceLanguage.ENGLISH),
            VoiceLanguage.ENGLISH.utterance("Stir for two minutes.", "搅拌两分钟。"))
    }

    @Test fun chineseModeKeepsOriginalTextWhenNoTranslationExists() {
        assertEquals(VoiceUtterance("盛出汤。", VoiceLanguage.MANDARIN),
            VoiceLanguage.MANDARIN.utterance("盛出汤。", null))
        assertEquals(VoiceUtterance("Serve the soup.", VoiceLanguage.ENGLISH),
            VoiceLanguage.MANDARIN.utterance("Serve the soup.", null))
    }
}
