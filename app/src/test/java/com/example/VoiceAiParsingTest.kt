package com.example

import android.speech.SpeechRecognizer
import com.example.audio.SpeechRecognizerController
import com.example.audio.VoiceRecorderManager
import com.example.model.SupportedCurrency
import com.example.parser.LocalLexiconParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceAiParsingTest {

    @Test
    fun detectsComplexMultilingualVoiceTranscriptsForAiRouting() {
        val transcript = "Split dinner 4500 with Sara"
        assertTrue(LocalLexiconParser.isComplexPhrase(transcript))
        val drafts = LocalLexiconParser.parse(transcript, SupportedCurrency.PKR)
        assertEquals(1, drafts.size)
        assertEquals(450_000L, drafts[0].amountMinor)
        assertTrue(drafts[0].splitSummary != null)
    }

    @Test
    fun parsesUsdVoiceTranscriptAndConvertsToBaseCurrency() {
        val drafts = LocalLexiconParser.parse(
            "Spent $14 on burger at McDonald's",
            SupportedCurrency.PKR
        )
        assertEquals(1, drafts.size)
        assertEquals(SupportedCurrency.USD, drafts[0].currency)
        assertEquals(1400L, drafts[0].amountMinor)
        assertEquals("Dining", drafts[0].category)
    }

    @Test
    fun buildsValidRiffWavHeaderForRecordedPcm() {
        val pcm = ByteArray(3200) { 1 }
        val wav = VoiceRecorderManager.buildWavBytes(pcm, 16_000)
        assertEquals(44 + pcm.size, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))
    }

    @Test
    fun normalizesSpeechRmsAndMapsErrorsSafely() {
        assertEquals(0.1f, SpeechRecognizerController.normalizeRmsDb(Float.NaN), 0.001f)
        assertEquals(0.08f, SpeechRecognizerController.normalizeRmsDb(-10f), 0.001f)
        assertEquals(1.0f, SpeechRecognizerController.normalizeRmsDb(15f), 0.001f)
        assertTrue(
            SpeechRecognizerController.mapErrorMessage(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
                .contains("permission", ignoreCase = true)
        )
        assertTrue(
            SpeechRecognizerController.mapErrorMessage(SpeechRecognizer.ERROR_AUDIO)
                .contains("Microphone", ignoreCase = true)
        )
        assertTrue(
            SpeechRecognizerController.mapErrorMessage(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
                .contains("language", ignoreCase = true)
        )
        assertTrue(
            SpeechRecognizerController.mapErrorMessage(SpeechRecognizer.ERROR_CLIENT)
                .contains("mic", ignoreCase = true)
        )
    }

    @Test
    fun resolvesSpeechLocaleForUrduPunjabiAndEnglish() {
        assertEquals("ur-PK", SpeechRecognizerController.resolveSpeechLocale(com.example.model.AppLanguage.UR, "en-GB"))
        assertEquals("pa-IN", SpeechRecognizerController.resolveSpeechLocale(com.example.model.AppLanguage.PA, "en-GB"))
        assertEquals("en-US", SpeechRecognizerController.resolveSpeechLocale(com.example.model.AppLanguage.EN, "en-GB"))
    }
}
