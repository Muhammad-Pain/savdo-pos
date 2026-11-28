package tj.atlas.kassa

import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Овози «Атлас» бо TextToSpeech-и Android (Google TTS, Samsung TTS …).
 * Агар сайт номи овозро надиҳад — овози зани русӣ интихоб мешавад.
 */
class Tts(private val a: MainActivity) : TextToSpeech.OnInitListener {
    private var engine: TextToSpeech? = null
    private var ready = false
    private var initDone = false
    private val pending = ArrayList<() -> Unit>()

    // Номҳои маълуми овозҳои зан/мард дар Google ва Samsung
    private val female = Regex("(x-ruc|x-ruf|x-dfc|smtf|female|#female)", RegexOption.IGNORE_CASE)
    private val male = Regex("(x-rud|x-rue|smtm|#male|(^|[^e])male)", RegexOption.IGNORE_CASE)

    fun warmUp() { if (engine == null) engine = TextToSpeech(a.applicationContext, this) }

    override fun onInit(status: Int) {
        val e = engine
        ready = status == TextToSpeech.SUCCESS && e != null
        initDone = true
        if (ready) {
            e!!.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String) { ev(utteranceId, "start") }
                override fun onDone(utteranceId: String) { ev(utteranceId, "end") }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String) { ev(utteranceId, "error", "synthesis-failed") }
                override fun onError(utteranceId: String, errorCode: Int) { ev(utteranceId, "error", "synthesis-failed") }
                override fun onStop(utteranceId: String, interrupted: Boolean) { ev(utteranceId, "end") }
            })
            a.emit("voices", JSONObject())
        }
        val list = ArrayList(pending); pending.clear()
        list.forEach { it() }
    }

    private fun ev(id: String, type: String, error: String? = null) {
        val o = JSONObject().put("id", id).put("type", type)
        if (error != null) o.put("error", error)
        a.emit("tts", o)
    }

    private fun ruVoices(): List<Voice> = try {
        engine?.voices?.filter { it.locale.language == "ru" && !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) } ?: emptyList()
    } catch (e: Exception) { emptyList() }

    private fun score(v: Voice): Int =
        (if (female.containsMatchIn(v.name)) 6 else 0) - (if (male.containsMatchIn(v.name)) 10 else 0) +
            (if (!v.isNetworkConnectionRequired) 2 else 0) + (if (v.quality >= Voice.QUALITY_HIGH) 2 else 0)

    fun voices(): String {
        val arr = JSONArray()
        val def = try { engine?.defaultVoice?.name } catch (e: Exception) { null }
        for (v in ruVoices()) arr.put(JSONObject().put("name", v.name).put("lang", v.locale.toLanguageTag())
            .put("network", v.isNetworkConnectionRequired).put("default", v.name == def)
            .put("female", female.containsMatchIn(v.name)).put("male", male.containsMatchIn(v.name)))
        return arr.toString()
    }

    fun speak(id: String, text: String, lang: String, rate: Double, pitch: Double, voiceName: String) {
        val job: () -> Unit = job@{
            val e = engine
            if (!ready || e == null) { ev(id, "error", "not-ready"); return@job }
            val chosen = (if (voiceName.isNotBlank()) ruVoices().firstOrNull { it.name == voiceName } else null)
                ?: ruVoices().maxByOrNull { score(it) }
            if (chosen != null) e.voice = chosen else e.language = Locale.forLanguageTag(lang.ifBlank { "ru-RU" })
            e.setSpeechRate(rate.toFloat().coerceIn(0.5f, 2f))
            e.setPitch(pitch.toFloat().coerceIn(0.5f, 2f))
            e.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), id)
        }
        a.runOnUiThread {
            warmUp()
            if (initDone) job() else pending.add(job)
        }
    }

    fun stop() { a.runOnUiThread { try { engine?.stop() } catch (e: Exception) { /* */ } } }

    fun shutdown() { try { engine?.shutdown() } catch (e: Exception) { /* */ }; engine = null }
}
