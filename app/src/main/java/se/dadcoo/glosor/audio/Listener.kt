package se.dadcoo.glosor.audio

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Kontrollerar uttal med telefonens taligenkänning – BARA om den kan köras helt på enheten
 * (Android 12+ med nedladdat språk). Finns den inte används egen jämförelse i stället.
 */
class Listener(private val ctx: Context) {
    private var rec: SpeechRecognizer? = null

    fun available(): Boolean =
        Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)

    private fun tag(lang: String) = when (lang) { "eng" -> "en-GB"; "deu" -> "de-DE"; "fra" -> "fr-FR"; "spa" -> "es-ES"; else -> "sv-SE" }

    private fun intent(lang: String) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag(lang))
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
    }

    /**
     * På vanlig Android (t.ex. Pixel med Googles taligenkänning) kan språkpaketet saknas.
     * Då ber vi systemet ladda ner det – det görs av systemets tjänst, inte av appen.
     */
    private fun requestModel(lang: String) {
        if (Build.VERSION.SDK_INT < 33) return
        try {
            val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
            r.triggerModelDownload(intent(lang))
            r.destroy()
        } catch (_: Exception) {}
    }

    fun listen(lang: String, onResult: (List<String>) -> Unit, onError: (String) -> Unit) {
        if (Build.VERSION.SDK_INT < 31) { onError("Kräver Android 12"); return }
        stop()
        val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx)
        rec = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                onResult(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: arrayListOf())
                stop()
            }
            override fun onError(error: Int) {
                onError(when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Hörde inget ord – försök igen"
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                        requestModel(lang)
                        "Språkpaketet för taligenkänning saknas – telefonen försöker hämta det. Bedöm själv så länge."
                    }
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Appen behöver tillgång till mikrofonen"
                    else -> "Taligenkänningen misslyckades ($error)"
                })
                stop()
            }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        r.startListening(intent(lang))
    }

    fun stop() {
        rec?.let { try { it.cancel(); it.destroy() } catch (_: Exception) {} }
        rec = null
    }
}
