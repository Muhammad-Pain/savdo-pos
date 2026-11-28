package tj.atlas.kassa

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import org.json.JSONObject

/**
 * Шинохтани овоз бо SpeechRecognizer-и Android. Агар хидмат иҷозат надошта бошад ё набошад,
 * тирезаи стандартии Google («Гӯед…») кушода мешавад — он худаш микрофонро мепурсад.
 * Ҳодисаҳо: start, partial {text}, result {text}, error {error}, end.
 */
class Speech(private val a: MainActivity) {
    private var rec: SpeechRecognizer? = null
    private var curId: String? = null
    private var gotResult = false

    private fun ev(id: String, type: String, vararg kv: Pair<String, Any?>) {
        val o = JSONObject().put("id", id).put("type", type)
        for ((k, v) in kv) o.put(k, v)
        a.emit("speech", o)
    }

    private fun intentFor(lang: String, partial: Boolean) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
        putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, partial)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, a.packageName)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
    }

    /** Дар UI thread даъват шавад */
    fun start(id: String, lang: String, partial: Boolean) {
        stop()
        curId = id
        gotResult = false
        if (!SpeechRecognizer.isRecognitionAvailable(a)) { startDialog(id, lang); return }
        val r = try { SpeechRecognizer.createSpeechRecognizer(a) } catch (e: Exception) { null }
        if (r == null) { startDialog(id, lang); return }
        rec = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { ev(id, "start") }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onPartialResults(partialResults: Bundle?) {
                val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!t.isNullOrBlank()) ev(id, "partial", "text" to t)
            }

            override fun onResults(results: Bundle?) {
                val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (t.isNullOrBlank()) ev(id, "error", "error" to "no-speech") else { gotResult = true; ev(id, "result", "text" to t) }
                finish(id)
            }

            override fun onError(error: Int) {
                // хидмат иҷозати микрофон надорад → тирезаи Google (он худаш иҷозат мепурсад)
                if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS || error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY && !gotResult) {
                    destroyRec()
                    startDialog(id, lang)
                    return
                }
                ev(id, "error", "error" to map(error))
                finish(id)
            }
        })
        try {
            r.startListening(intentFor(lang, partial))
        } catch (e: Exception) {
            destroyRec()
            startDialog(id, lang)
        }
    }

    private fun startDialog(id: String, lang: String) {
        val i = intentFor(lang, false).putExtra(RecognizerIntent.EXTRA_PROMPT, "Гӯед…")
        val started = a.startForResult(i, MainActivity.REQ_SPEECH) { code, data ->
            val t = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            when {
                code == Activity.RESULT_OK && !t.isNullOrBlank() -> ev(id, "result", "text" to t)
                code == Activity.RESULT_OK -> ev(id, "error", "error" to "no-speech")
                else -> ev(id, "error", "error" to "aborted")
            }
            ev(id, "end")
            if (curId == id) curId = null
        }
        if (started) ev(id, "start")
        else {
            ev(id, "error", "error" to "service-not-allowed")
            ev(id, "end")
        }
    }

    private fun finish(id: String) {
        ev(id, "end")
        if (curId == id) curId = null
        destroyRec()
    }

    private fun destroyRec() {
        try { rec?.destroy() } catch (e: Exception) { /* */ }
        rec = null
    }

    fun stop() {
        val r = rec ?: return
        try { r.stopListening() } catch (e: Exception) { /* */ }
        // натиҷаи охирин ҳанӯз метавонад ояд — onResults/onError «end»-ро мефиристад
    }

    private fun map(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "no-speech"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "not-allowed"
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> "network"
        SpeechRecognizer.ERROR_AUDIO -> "audio-capture"
        else -> if (Build.VERSION.SDK_INT >= 31 && (code == 12 || code == 13)) "language-not-supported" else "aborted"
    }
}
