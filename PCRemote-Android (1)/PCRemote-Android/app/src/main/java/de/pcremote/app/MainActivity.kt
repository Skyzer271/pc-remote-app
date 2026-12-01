package de.pcremote.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URL
import java.util.Collections
import kotlin.concurrent.thread

class MainActivity : Activity() {

    private val bgColor = Color.parseColor("#04050C")
    private val cyan = Color.parseColor("#00E5FF")
    private val magenta = Color.parseColor("#FF2BD6")
    private val muted = Color.parseColor("#8DA3C6")
    private val reqFile = 4711

    private lateinit var prefs: SharedPreferences
    private lateinit var web: WebView
    private lateinit var overlay: LinearLayout
    private lateinit var titleView: TextView
    private lateinit var infoView: TextView
    private val ui = Handler(Looper.getMainLooper())
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var lastLoadFailed = false

    @Volatile
    private var polling = false

    @Volatile
    private var alive = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("pcremote", Context.MODE_PRIVATE)
        window.statusBarColor = bgColor
        window.navigationBarColor = bgColor

        val root = FrameLayout(this)
        root.setBackgroundColor(bgColor)

        web = WebView(this)
        web.setBackgroundColor(bgColor)
        overlay = buildOverlay()
        overlay.visibility = View.GONE
        setupWebView()

        val match = ViewGroup.LayoutParams.MATCH_PARENT
        root.addView(web, FrameLayout.LayoutParams(match, match))
        root.addView(overlay, FrameLayout.LayoutParams(match, match))
        setContentView(root)

        if (serverUrl().isEmpty()) showSettings(true) else web.loadUrl(serverUrl())
    }

    // ------------------------------------------------------------------ WebView
    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.allowFileAccess = false
        s.allowContentAccess = false
        s.setSupportZoom(false)
        CookieManager.getInstance().setAcceptCookie(true)
        web.addJavascriptInterface(Bridge(), "PCRemoteApp")

        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                lastLoadFailed = false
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    lastLoadFailed = true
                    showOffline("Der PC antwortet nicht.")
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (!lastLoadFailed) hideOverlay()
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val baseHost = Uri.parse(serverUrl()).host
                if (request.url.host == baseHost) return false
                startActivity(Intent(Intent.ACTION_VIEW, request.url))
                return true
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: WebChromeClient.FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = filePathCallback
                return try {
                    startActivityForResult(fileChooserParams.createIntent(), reqFile)
                    true
                } catch (e: Exception) {
                    fileCallback = null
                    false
                }
            }
        }

        web.setDownloadListener(DownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            try {
                val name = URLUtil.guessFileName(url, contentDisposition, mimeType)
                val req = DownloadManager.Request(Uri.parse(url))
                req.addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url) ?: "")
                req.addRequestHeader("User-Agent", userAgent)
                req.setMimeType(mimeType)
                req.setTitle(name)
                req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
                (getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
                Toast.makeText(this, "Download: $name", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Download fehlgeschlagen: ${e.message}", Toast.LENGTH_LONG).show()
            }
        })
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == reqFile) {
            val result = WebChromeClient.FileChooserParams.parseResult(resultCode, data)
            fileCallback?.onReceiveValue(result)
            fileCallback = null
        } else {
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (overlay.visibility != View.VISIBLE && web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        alive = false
        web.destroy()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ Bruecke zur Webseite
    inner class Bridge {
        @JavascriptInterface
        fun isApp(): Boolean = true

        @JavascriptInterface
        fun openSettings() {
            ui.post { showSettings(false) }
        }
    }

    // ------------------------------------------------------------------ Einstellungen
    private fun serverUrl(): String {
        var u = prefs.getString("url", "").orEmpty().trim()
        if (u.isEmpty()) return ""
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "http://$u"
        if (u.startsWith("http://") && Uri.parse(u).port == -1) u = u.trimEnd('/') + ":8765"
        return u.trimEnd('/')
    }

    private fun showSettings(first: Boolean) {
        val pad = dp(20)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(pad, pad, pad, 0)

        val url = EditText(this)
        url.hint = "Server, z. B. 100.64.0.5:8765"
        url.setText(prefs.getString("url", ""))
        url.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI

        val mac = EditText(this)
        mac.hint = "MAC des PCs (AA:BB:CC:DD:EE:FF)"
        mac.setText(prefs.getString("mac", ""))
        mac.inputType = InputType.TYPE_CLASS_TEXT

        col.addView(url)
        col.addView(mac)

        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (first) "Willkommen - bitte einrichten" else "Einstellungen")
            .setView(col)
            .setCancelable(!first)
            .setPositiveButton("Speichern") { _, _ ->
                prefs.edit()
                    .putString("url", url.text.toString().trim())
                    .putString("mac", mac.text.toString().trim())
                    .apply()
                if (serverUrl().isNotEmpty()) web.loadUrl(serverUrl())
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    // ------------------------------------------------------------------ Offline-Seite
    private fun buildOverlay(): LinearLayout {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER
        box.setBackgroundColor(bgColor)
        box.setPadding(dp(28), dp(28), dp(28), dp(28))
        box.isClickable = true

        val brand = label("PC//REMOTE", 12f, cyan, true)
        brand.letterSpacing = 0.3f
        titleView = label("", 20f, Color.WHITE, true)
        infoView = label("", 14f, muted, false)

        box.addView(brand)
        box.addView(titleView)
        box.addView(infoView)
        box.addView(button("PC EINSCHALTEN", true) { wakeAndWait() })
        box.addView(button("ERNEUT VERSUCHEN", false) { retry() })
        box.addView(button("EINSTELLUNGEN", false) { showSettings(false) })
        return box
    }

    private fun showOffline(msg: String) {
        ui.post {
            titleView.text = "PC NICHT ERREICHBAR"
            infoView.text = msg + "\n\nIst der PC aus? Tippe auf PC EINSCHALTEN (klappt im Heimnetz-WLAN)."
            overlay.visibility = View.VISIBLE
        }
    }

    private fun hideOverlay() {
        ui.post { overlay.visibility = View.GONE }
    }

    private fun retry() {
        if (serverUrl().isEmpty()) {
            showSettings(true)
            return
        }
        infoView.text = "Verbinde ..."
        web.loadUrl(serverUrl())
    }

    // ------------------------------------------------------------------ Wake-on-LAN
    private fun wakeAndWait() {
        infoView.text = "Sende Wecksignal ..."
        thread {
            val msg = sendWake()
            ui.post {
                infoView.text = msg + "\n\nIch warte, bis der PC antwortet ..."
                startPolling()
            }
        }
    }

    private fun parseMac(text: String): ByteArray? {
        val hex = text.replace(":", "").replace("-", "").trim()
        if (hex.length != 12) return null
        return try {
            ByteArray(6) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        } catch (e: NumberFormatException) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun onWifi(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        return cm.allNetworks.any { n ->
            cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
    }

    private fun sendWake(): String {
        val mac = parseMac(prefs.getString("mac", "").orEmpty())
            ?: return "Keine gueltige MAC-Adresse gespeichert (Einstellungen)."
        val packet = ByteArray(6 + 16 * 6)
        for (i in 0 until 6) packet[i] = 0xFF.toByte()
        for (i in 0 until 16) System.arraycopy(mac, 0, packet, 6 + i * 6, 6)

        val targets = mutableSetOf("255.255.255.255")
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.let { Collections.list(it) } ?: emptyList()
            for (ni in interfaces) {
                if (!ni.isUp || ni.isLoopback) continue
                for (ia in ni.interfaceAddresses) {
                    ia.broadcast?.hostAddress?.let { targets.add(it) }
                }
            }
        } catch (e: Exception) {
            // nur Standard-Broadcast verwenden
        }

        var sent = 0
        try {
            val socket = DatagramSocket()
            socket.setBroadcast(true)
            for (t in targets) {
                for (port in intArrayOf(9, 7)) {
                    try {
                        socket.send(DatagramPacket(packet, packet.size, InetAddress.getByName(t), port))
                        sent++
                    } catch (e: Exception) {
                        // naechstes Ziel
                    }
                }
            }
            socket.close()
        } catch (e: Exception) {
            return "Senden fehlgeschlagen: ${e.message}"
        }

        if (sent == 0) return "Wecksignal konnte nicht gesendet werden."
        val hint = if (onWifi()) "" else " Hinweis: Kein WLAN erkannt, im Heimnetz-WLAN klappt es zuverlaessiger."
        return "Wecksignal gesendet. Der PC braucht ca. 30-60 Sekunden.$hint"
    }

    private fun reachable(): Boolean {
        return try {
            val c = URL(serverUrl() + "/login").openConnection() as HttpURLConnection
            c.connectTimeout = 2500
            c.readTimeout = 2500
            c.instanceFollowRedirects = false
            val code = c.responseCode
            c.disconnect()
            code in 200..399
        } catch (e: Exception) {
            false
        }
    }

    private fun startPolling() {
        if (polling || serverUrl().isEmpty()) return
        polling = true
        thread {
            val started = System.currentTimeMillis()
            while (alive && polling && System.currentTimeMillis() - started < 240_000) {
                if (reachable()) {
                    polling = false
                    ui.post { web.loadUrl(serverUrl()) }
                    return@thread
                }
                Thread.sleep(3000)
            }
            polling = false
            ui.post {
                if (alive) {
                    infoView.text = "Der PC hat sich nicht gemeldet. Pruefe LAN-Kabel, BIOS-Einstellung " +
                        "(Wake on LAN), ob Windows angemeldet ist und ob Tailscale laeuft."
                }
            }
        }
    }

    // ------------------------------------------------------------------ Hilfsfunktionen
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun label(text: String, size: Float, color: Int, bold: Boolean): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(color)
        t.typeface = Typeface.create(Typeface.MONOSPACE, if (bold) Typeface.BOLD else Typeface.NORMAL)
        t.gravity = Gravity.CENTER
        t.setPadding(0, dp(6), 0, dp(6))
        return t
    }

    private fun button(text: String, primary: Boolean, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = text
        b.isAllCaps = false
        b.textSize = 14f
        b.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        val colors = if (primary) intArrayOf(cyan, magenta) else intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT)
        val bg = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors)
        bg.cornerRadius = dp(6).toFloat()
        bg.setStroke(dp(1), if (primary) Color.TRANSPARENT else cyan)
        b.background = bg
        b.setTextColor(if (primary) Color.parseColor("#001018") else cyan)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(54))
        lp.topMargin = dp(12)
        b.layoutParams = lp
        b.setOnClickListener { onClick() }
        return b
    }
}
