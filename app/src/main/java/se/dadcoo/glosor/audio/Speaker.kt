package se.dadcoo.glosor.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Uppläsning med telefonens inbyggda (offline) talsyntes. Tyst om ingen röst finns. */
class Speaker(ctx: Context) {
    private var ready = false
    private val tts: TextToSpeech = TextToSpeech(ctx.applicationContext) { status -> ready = status == TextToSpeech.SUCCESS }

    fun speak(text: String, lang: String) {
        if (!ready || text.isBlank()) return
        val locale = when (lang) {
            "eng" -> Locale.UK
            "deu" -> Locale.GERMANY
            "fra" -> Locale.FRANCE
            "spa" -> Locale("es", "ES")
            else -> Locale("sv", "SE")
        }
        val r = tts.setLanguage(locale)
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            if (lang == "eng") tts.setLanguage(Locale.US) else return
        }
        tts.setSpeechRate(0.9f)
        tts.speak(text.replace("/", ", "), TextToSpeech.QUEUE_FLUSH, null, "glosa")
    }

    fun shutdown() = tts.shutdown()
}
