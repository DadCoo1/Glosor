package se.dadcoo.glosor.audio

import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** Uppläsning med telefonens inbyggda (offline) talsyntes. */
class Speaker(ctx: Context) {
    var ready by mutableStateOf(false)
        private set
    private val tts: TextToSpeech = TextToSpeech(ctx.applicationContext) { status ->
        ready = status == TextToSpeech.SUCCESS
        if (ready) listen()
    }

    // Talmotorn kan säga ja till språket men ändå misslyckas (rösten inte nedladdad, inget nät): fånga felet
    private fun listen() {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) {}
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { fail(id) }
            override fun onError(id: String?, errorCode: Int) { fail(id) }
            private fun fail(id: String?) {
                if (id != null && id.startsWith("geo:")) failedTag = id.removePrefix("geo:")
            }
        })
    }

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

    enum class VoiceStatus { OK, NOT_DOWNLOADED, MISSING }

    /** Senaste språk (BCP-47) där uppläsningen misslyckades, t.ex. för att rösten inte var nedladdad */
    var failedTag by mutableStateOf<String?>(null)

    /** Bästa rösten för ett språk: nedladdad och lokal först, sedan nedladdad, sist en som måste laddas ner. */
    private fun bestVoice(loc: Locale): Voice? {
        val all = try { tts.voices } catch (e: Exception) { null } ?: return null
        val iso3 = try { loc.isO3Language } catch (e: Exception) { loc.language }
        val same = all.filter { v ->
            val l = v.locale
            l.language == loc.language || (try { l.isO3Language } catch (e: Exception) { l.language }) == iso3
        }
        if (same.isEmpty()) return null
        fun installed(v: Voice) = TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in (v.features ?: emptySet())
        return same.sortedWith(compareBy<Voice>(
            { !installed(it) },
            { it.isNetworkConnectionRequired },
            { it.locale.country != loc.country },
            { it.quality.unaryMinus() },
        )).first()
    }

    /** Finns en röst för språkkoden, och är den nedladdad? */
    fun voiceStatus(tag: String): VoiceStatus? {
        if (!ready) return null
        val loc = Locale.forLanguageTag(tag)
        val v = bestVoice(loc)
        if (v == null) {
            // Vissa talmotorer listar inga röster: fråga språket direkt
            return when (tts.isLanguageAvailable(loc)) {
                TextToSpeech.LANG_MISSING_DATA -> VoiceStatus.NOT_DOWNLOADED
                TextToSpeech.LANG_NOT_SUPPORTED -> VoiceStatus.MISSING
                else -> VoiceStatus.OK
            }
        }
        return if (TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in (v.features ?: emptySet())) VoiceStatus.NOT_DOWNLOADED else VoiceStatus.OK
    }

    /**
     * Läser upp med en valfri språkkod (t.ex. "is-IS"). Saknas rösten läses texten med svensk röst i stället
     * (så att man ändå hör något) och statusen talar om varför.
     */
    fun speakTag(text: String, tag: String, slow: Boolean = false, fallbackText: String = text): VoiceStatus {
        if (!ready || text.isBlank()) return VoiceStatus.OK
        val loc = Locale.forLanguageTag(tag)
        val status = voiceStatus(tag) ?: VoiceStatus.OK
        tts.setSpeechRate(if (slow) 0.5f else 0.9f)
        if (status == VoiceStatus.OK) {
            val v = bestVoice(loc)
            val ok = if (v != null) (try { tts.setVoice(v) } catch (e: Exception) { TextToSpeech.ERROR }) == TextToSpeech.SUCCESS
                     else tts.setLanguage(loc).let { it != TextToSpeech.LANG_MISSING_DATA && it != TextToSpeech.LANG_NOT_SUPPORTED }
            if (ok) {
                failedTag = null
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "geo:$tag")
                return VoiceStatus.OK
            }
        }
        failedTag = tag
        tts.setLanguage(Locale("sv", "SE"))
        tts.speak(fallbackText, TextToSpeech.QUEUE_FLUSH, null, "fallback")
        return if (status == VoiceStatus.OK) VoiceStatus.NOT_DOWNLOADED else status
    }

    /** Öppnar talmotorns sida för att ladda ner röster. */
    fun openVoiceDownload(ctx: Context) {
        val intents = listOf(
            Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply { tts.defaultEngine?.let { setPackage(it) } },
            Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA),
            Intent("com.android.settings.TTS_SETTINGS"),
        )
        for (i in intents) {
            try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (e: Exception) { }
        }
    }

    fun shutdown() = tts.shutdown()
}
