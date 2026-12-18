package se.dadcoo.glosor.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** Uppläsning med telefonens inbyggda (offline) talsyntes. */
class Speaker(ctx: Context) {
    var ready by mutableStateOf(false)
        private set
    private val tts: TextToSpeech = TextToSpeech(ctx.applicationContext) { status -> ready = status == TextToSpeech.SUCCESS }

    fun locale(lang: String): Locale = when (lang) {
        "eng" -> Locale.UK
        "deu" -> Locale.GERMANY
        "fra" -> Locale.FRANCE
        "spa" -> Locale("es", "ES")
        else -> Locale("sv", "SE")
    }

    /** Finns en röst för språket? (null = talsyntesen har inte startat än) */
    private val voiceCache = HashMap<String, Boolean>()

    fun hasVoice(lang: String): Boolean? {
        if (!ready) return null
        voiceCache[lang]?.let { return it }
        return checkVoice(lang).also { voiceCache[lang] = it }
    }

    private fun checkVoice(lang: String): Boolean {
        val r = tts.isLanguageAvailable(locale(lang))
        if (r >= TextToSpeech.LANG_AVAILABLE) return true
        return lang == "eng" && tts.isLanguageAvailable(Locale.US) >= TextToSpeech.LANG_AVAILABLE
    }

    fun speak(text: String, lang: String, slow: Boolean = false) {
        if (!ready || text.isBlank()) return
        val r = tts.setLanguage(locale(lang))
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            if (lang == "eng") tts.setLanguage(Locale.US) else return
        }
        tts.setSpeechRate(if (slow) 0.5f else 0.9f)
        tts.speak(text.replace("/", ", "), TextToSpeech.QUEUE_FLUSH, null, "glosa")
    }

    /** Läser upp med en valfri språkkod (t.ex. "de-CH"). Returnerar false om rösten saknas. */
    fun speakTag(text: String, tag: String, slow: Boolean = false): Boolean {
        if (!ready || text.isBlank()) return false
        val loc = Locale.forLanguageTag(tag)
        var r = tts.setLanguage(loc)
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            r = tts.setLanguage(Locale(loc.language))
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) return false
        }
        tts.setSpeechRate(if (slow) 0.5f else 0.9f)
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "geo")
        return true
    }

    fun shutdown() = tts.shutdown()
}
