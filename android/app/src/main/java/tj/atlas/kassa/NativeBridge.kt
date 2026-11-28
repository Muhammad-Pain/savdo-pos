package tj.atlas.kassa

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.print.PrintAttributes
import android.print.PrintManager
import android.provider.MediaStore
import android.provider.Settings
import android.util.Base64
import android.webkit.JavascriptInterface
import androidx.core.content.FileProvider
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Пули JavaScript ↔ Android. Номи объект дар саҳифа: window.AtlasNative.
 * Ҳар метод танҳо барои саҳифаҳои худи «Атлас» кор мекунад.
 * Ҷавобҳои дарозмуддат бо ҳодиса бармегарданд: window.__atlasNative.emit(type, json).
 */
class NativeBridge(private val a: MainActivity) {
    private val speech by lazy { Speech(a) }
    private val tts by lazy { Tts(a) }
    private val bt by lazy { BtPrinter(a) }

    init { a.runOnUiThread { tts.warmUp() } }   // овозҳо пешакӣ омода мешаванд

    private fun ok(): Boolean = a.currentHost in MainActivity.HOSTS
    private fun ev(type: String, id: String, vararg kv: Pair<String, Any?>) {
        val o = JSONObject().put("id", id)
        for ((k, v) in kv) o.put(k, v)
        a.emit(type, o)
    }

    @JavascriptInterface
    fun info(): String {
        val f = JSONArray().put("speech").put("tts").put("bt").put("print").put("share").put("files").put("scan")
        return JSONObject()
            .put("platform", "android")
            .put("version", BuildConfig.VERSION_NAME)
            .put("build", BuildConfig.VERSION_CODE)
            .put("sdk", Build.VERSION.SDK_INT)
            .put("model", Build.MANUFACTURER + " " + Build.MODEL)
            .put("features", f)
            .toString()
    }

    // ---------- Шунидани овоз ----------
    @JavascriptInterface
    fun listen(id: String, lang: String, partial: Boolean) {
        if (!ok()) return
        a.withPermissions(arrayOf(Manifest.permission.RECORD_AUDIO)) { granted ->
            if (!granted) {
                ev("speech", id, "type" to "error", "error" to "not-allowed")
                ev("speech", id, "type" to "end")
            } else speech.start(id, lang.ifBlank { "ru-RU" }, partial)
        }
    }

    @JavascriptInterface
    fun stopListening() { a.runOnUiThread { speech.stop() } }

    // ---------- Овози зан (TTS) ----------
    @JavascriptInterface
    fun speak(id: String, text: String, lang: String, rate: Double, pitch: Double, voice: String) {
        if (!ok()) return
        tts.speak(id, text, lang, rate, pitch, voice)
    }

    @JavascriptInterface
    fun stopSpeaking() { tts.stop() }

    @JavascriptInterface
    fun voices(): String = tts.voices()

    // ---------- Фиристодан ----------
    @JavascriptInterface
    fun share(text: String, url: String) {
        if (!ok()) return
        val body = listOf(text, url).filter { it.isNotBlank() }.joinToString("\n")
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body)
        a.runOnUiThread { a.startActivity(Intent.createChooser(i, "Фиристодан").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    @JavascriptInterface
    fun shareFile(name: String, mime: String, b64: String, text: String) {
        if (!ok()) return
        try {
            val dir = File(a.cacheDir, "share").apply { mkdirs() }
            val f = File(dir, safeName(name))
            f.writeBytes(Base64.decode(b64, Base64.DEFAULT))
            val uri = FileProvider.getUriForFile(a, a.packageName + ".files", f)
            val i = Intent(Intent.ACTION_SEND).setType(mime.ifBlank { "application/octet-stream" })
                .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (text.isNotBlank()) i.putExtra(Intent.EXTRA_TEXT, text)
            a.runOnUiThread { a.startActivity(Intent.createChooser(i, "Фиристодан").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        } catch (e: Exception) {
            a.toast("Фиристода нашуд: ${e.message}")
        }
    }

    /** Файл ба «Download/Atlas» захира мешавад */
    @JavascriptInterface
    fun saveFile(name: String, mime: String, b64: String) {
        if (!ok()) return
        try {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            val fname = safeName(name)
            if (Build.VERSION.SDK_INT >= 29) {
                val cv = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fname)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime.ifBlank { "application/octet-stream" })
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Atlas")
                }
                val uri = a.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv) ?: throw IllegalStateException("MediaStore")
                a.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                a.toast("Захира шуд: Download/Atlas/$fname")
            } else {
                val dir = File(a.getExternalFilesDir(null), "Download").apply { mkdirs() }
                val f = File(dir, fname)
                f.writeBytes(bytes)
                val uri = FileProvider.getUriForFile(a, a.packageName + ".files", f)
                val i = Intent(Intent.ACTION_SEND).setType(mime.ifBlank { "application/octet-stream" })
                    .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                a.runOnUiThread { a.startActivity(Intent.createChooser(i, fname).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        } catch (e: Exception) {
            a.toast("Захира нашуд: ${e.message}")
        }
    }

    // ---------- Чопи система (принтерҳои Wi-Fi, PDF) ----------
    @JavascriptInterface
    fun print(title: String) {
        if (!ok()) return
        a.runOnUiThread {
            val pm = a.getSystemService(Context.PRINT_SERVICE) as PrintManager
            val name = title.ifBlank { "Атлас" }
            pm.print(name, a.web.createPrintDocumentAdapter(name), PrintAttributes.Builder().build())
        }
    }

    // ---------- Принтери Bluetooth ----------
    @JavascriptInterface
    fun btDevices(): String = if (ok()) bt.devices() else "[]"

    @JavascriptInterface
    fun btPermission(id: String) {
        if (Build.VERSION.SDK_INT < 31) { ev("btperm", id, "ok" to true); return }
        a.withPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT)) { granted -> ev("btperm", id, "ok" to granted) }
    }

    @JavascriptInterface
    fun btPrint(id: String, address: String, b64: String) {
        if (!ok()) return
        val data = try { Base64.decode(b64, Base64.DEFAULT) } catch (e: Exception) { ev("bt", id, "ok" to false, "error" to "BAD_DATA"); return }
        bt.print(id, address, data)
    }

    @JavascriptInterface
    fun openBtSettings() {
        a.runOnUiThread {
            try { a.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { /* */ }
        }
    }

    @JavascriptInterface
    fun openAppSettings() {
        a.runOnUiThread {
            try {
                a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) { /* */ }
        }
    }

    // ---------- Скани штрих-код (Google Code Scanner) ----------
    @JavascriptInterface
    fun scan(id: String) {
        if (!ok()) return
        a.runOnUiThread {
            try {
                GmsBarcodeScanning.getClient(a).startScan()
                    .addOnSuccessListener { b -> ev("scan", id, "ok" to true, "code" to (b.rawValue ?: "")) }
                    .addOnCanceledListener { ev("scan", id, "ok" to false, "error" to "CANCELLED") }
                    .addOnFailureListener { e -> ev("scan", id, "ok" to false, "error" to (e.message ?: "SCAN_FAILED")) }
            } catch (e: Exception) {
                ev("scan", id, "ok" to false, "error" to (e.message ?: "SCAN_FAILED"))
            }
        }
    }

    @JavascriptInterface
    fun openExternal(url: String) {
        if (!ok()) return
        a.runOnUiThread { a.openExternal(Uri.parse(url)) }
    }

    fun destroy() {
        try { speech.stop() } catch (e: Exception) { /* */ }
        try { tts.shutdown() } catch (e: Exception) { /* */ }
        try { bt.close() } catch (e: Exception) { /* */ }
    }

    private fun safeName(n: String): String = n.replace(Regex("[^\\p{L}\\p{N}._ -]"), "_").take(80).ifBlank { "atlas-file" }
}
