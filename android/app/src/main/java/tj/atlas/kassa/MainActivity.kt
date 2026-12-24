package tj.atlas.kassa

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import org.json.JSONObject

/**
 * «Атлас» — касса. Сайт (atlas-kassa.vercel.app) дар WebView кушода мешавад,
 * то ҳама навигариҳо бе насби дубора фавран бирасанд. Барнома ба сайт он чизеро медиҳад,
 * ки браузер дар Android намедиҳад: шинохтани овоз, овози зан, принтери Bluetooth-и классикӣ,
 * чоп, фиристодани файл ва скани штрих-код.
 */
class MainActivity : Activity() {
    companion object {
        const val HOME = "http://localhost:8080/"
        val HOSTS = setOf("localhost", "atlas-kassa.vercel.app", "savdo-pos-eight.vercel.app", "savdo-pos-darvesh1.vercel.app")
        private const val REQ_FILE = 7001
        const val REQ_SPEECH = 7002
    }

    lateinit var web: WebView
        private set
    lateinit var bridge: NativeBridge
        private set
    @Volatile var currentHost: String? = null
        private set

    private var fileCb: ValueCallback<Array<Uri>>? = null
    private val permCallbacks = HashMap<Int, (Boolean) -> Unit>()
    private var permSeq = 100
    private val resultCallbacks = HashMap<Int, (Int, Intent?) -> Unit>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        setContentView(web)
        setupWeb()
        if (savedInstanceState != null && web.restoreState(savedInstanceState) != null) return
        web.loadUrl(startUrl(intent))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val u = intent.data
        if (u != null && u.host in HOSTS) web.loadUrl(u.toString())
    }

    private fun startUrl(i: Intent?): String {
        val u = i?.data
        return if (u != null && u.host in HOSTS) u.toString() else HOME
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun setupWeb() {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = true
        s.mediaPlaybackRequiresUserGesture = false
        s.javaScriptCanOpenWindowsAutomatically = true
        s.setSupportMultipleWindows(false)
        s.allowFileAccess = intent?.getStringExtra("m") == "B"
        android.util.Log.i("AtlasPhoto", "MODE ${intent?.getStringExtra("m")}")
        s.allowContentAccess = true
        s.textZoom = 100
        s.useWideViewPort = true
        s.loadWithOverviewMode = true
        s.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        s.setGeolocationEnabled(true)
        s.userAgentString = s.userAgentString + " AtlasAndroid/" + BuildConfig.VERSION_NAME
        CookieManager.getInstance().setAcceptCookie(true)

        bridge = NativeBridge(this)
        web.addJavascriptInterface(bridge, "AtlasNative")

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                if (request.isForMainFrame) handleUrl(request.url) else false

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                currentHost = url?.let { Uri.parse(it).host }
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                currentHost = url?.let { Uri.parse(it).host }
            }

            override fun onPageFinished(view: WebView, url: String?) {
                currentHost = url?.let { Uri.parse(it).host }
                CookieManager.getInstance().flush()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) showOffline()
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                recreate()
                return true
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                runOnUiThread { handleWebPermission(request) }
            }

            override fun onShowFileChooser(view: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                fileCb?.onReceiveValue(null)
                fileCb = cb
                if (BuildConfig.DEBUG) params.createIntent().let { android.util.Log.i("AtlasPhoto", "mode=${params.mode} intent=$it multi=${it.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)} cap=${params.isCaptureEnabled}") }
                return try {
                    startActivityForResult(params.createIntent(), REQ_FILE)
                    true
                } catch (e: ActivityNotFoundException) {
                    fileCb = null
                    false
                }
            }

            override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
                val host = Uri.parse(origin).host
                if (host !in HOSTS) { callback.invoke(origin, false, false); return }
                withPermissions(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)) { ok ->
                    callback.invoke(origin, ok, false)
                }
            }
        }

        web.setDownloadListener { url, _, _, _, _ ->
            if (url.startsWith("http")) openExternal(Uri.parse(url))
        }
    }

    /** Саҳифаҳои худи «Атлас» дар барнома; дигар ҳама (WhatsApp, занг, харита) — дар барномаҳои телефон */
    private fun handleUrl(u: Uri): Boolean {
        val scheme = u.scheme ?: return false
        if ((scheme == "https" || scheme == "http") && u.host in HOSTS) return false
        if (scheme == "intent") {
            try {
                val i = Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME)
                i.addCategory(Intent.CATEGORY_BROWSABLE)
                i.component = null
                i.selector = null
                startActivity(i)
            } catch (e: Exception) {
                val fb = try { Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME).getStringExtra("browser_fallback_url") } catch (x: Exception) { null }
                if (fb != null) openExternal(Uri.parse(fb))
            }
            return true
        }
        openExternal(u)
        return true
    }

    fun openExternal(u: Uri) {
        try {
            val i = if (u.scheme == "tel") Intent(Intent.ACTION_DIAL, u) else Intent(Intent.ACTION_VIEW, u)
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            toast("Барнома барои кушодан ёфт нашуд")
        }
    }

    private fun showOffline() {
        val html = """
            <!doctype html><html lang="tg"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <style>body{margin:0;min-height:100vh;display:grid;place-items:center;background:#141A3A;color:#fff;font-family:sans-serif;text-align:center;padding:24px;box-sizing:border-box}
            .c{max-width:340px}h1{font-size:22px;margin:16px 0 8px}p{opacity:.8;line-height:1.5}
            a{display:inline-block;margin-top:18px;background:#E0A526;color:#141A3A;font-weight:700;padding:14px 26px;border-radius:14px;text-decoration:none}</style></head>
            <body><div class="c"><div style="font-size:54px">📶</div><h1>Интернет нест</h1>
            <p>Пайвастро санҷед. Агар «Атлас» пеш кушода шуда бошад, касса бе интернет ҳам кор мекунад — дубора кӯшиш кунед.</p>
            <a href="$HOME">Аз нав кӯшиш</a></div></body></html>
        """.trimIndent()
        web.loadDataWithBaseURL(HOME, html, "text/html", "utf-8", HOME)
    }

    private fun handleWebPermission(req: PermissionRequest) {
        if (req.origin?.host !in HOSTS) { req.deny(); return }
        val need = ArrayList<String>()
        if (req.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) need += android.Manifest.permission.RECORD_AUDIO
        if (req.resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)) need += android.Manifest.permission.CAMERA
        withPermissions(need.toTypedArray()) { ok -> if (ok) req.grant(req.resources) else req.deny() }
    }

    /** Иҷозатҳои Android; cb дар UI thread даъват мешавад */
    fun withPermissions(perms: Array<String>, cb: (Boolean) -> Unit) {
        runOnUiThread {
            val missing = perms.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
            if (missing.isEmpty()) { cb(true); return@runOnUiThread }
            val code = permSeq++
            permCallbacks[code] = cb
            requestPermissions(missing.toTypedArray(), code)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val cb = permCallbacks.remove(requestCode) ?: return
        cb(grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED })
    }

    fun startForResult(i: Intent, code: Int, cb: (Int, Intent?) -> Unit): Boolean {
        return try {
            resultCallbacks[code] = cb
            startActivityForResult(i, code)
            true
        } catch (e: ActivityNotFoundException) {
            resultCallbacks.remove(code)
            false
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQ_FILE) {
            if (BuildConfig.DEBUG) android.util.Log.i("AtlasPhoto", "code=$resultCode data=${data?.data} clip=${data?.clipData?.itemCount} parse=${WebChromeClient.FileChooserParams.parseResult(resultCode, data)?.size}")
            var res = WebChromeClient.FileChooserParams.parseResult(resultCode, data)
            for (u in res ?: emptyArray()) try {
                val n = contentResolver.openInputStream(u)!!.use { it.readBytes().size }
                android.util.Log.i("AtlasPhoto", "native read $u -> $n type=${contentResolver.getType(u)}")
                contentResolver.query(u, null, null, null, null)?.use { c -> if (c.moveToFirst()) android.util.Log.i("AtlasPhoto", "cols " + c.columnNames.joinToString { k -> k + "=" + c.getString(c.getColumnIndex(k)) }) }
            } catch (e: Exception) { android.util.Log.i("AtlasPhoto", "native read failed $e") }
            if (intent?.getStringExtra("m") == "C") res = res?.map { u ->
                val f = java.io.File(cacheDir, "pick-" + System.nanoTime() + ".jpg")
                contentResolver.openInputStream(u)!!.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
                Uri.fromFile(f)
            }?.toTypedArray()
            android.util.Log.i("AtlasPhoto", "give ${res?.joinToString()}")
            fileCb?.onReceiveValue(res)
            fileCb = null
            return
        }
        val cb = resultCallbacks.remove(requestCode)
        if (cb != null) { cb(resultCode, data); return }
        super.onActivityResult(requestCode, resultCode, data)
    }

    /** Ҳодиса ба JavaScript: window.__atlasNative.emit(type, json) */
    fun emit(type: String, data: JSONObject) {
        val js = "window.__atlasNative&&window.__atlasNative.emit(" + JSONObject.quote(type) + "," + JSONObject.quote(data.toString()) + ")"
        runOnUiThread { if (!isFinishing) web.evaluateJavascript(js, null) }
    }

    fun toast(msg: String) = runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onPause() {
        super.onPause()
        web.onPause()
        CookieManager.getInstance().flush()
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
    }

    override fun onDestroy() {
        bridge.destroy()
        web.destroy()
        super.onDestroy()
    }

}
