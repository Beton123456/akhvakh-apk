package com.akhvakh.media

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import fi.iki.elonen.NanoHTTPD
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL
import java.net.URLDecoder

class PairServer(private val cb: (String) -> Unit) : NanoHTTPD(8080) {
    private val page = "<html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'></head>" +
        "<body style='font-family:sans-serif;padding:16px'><h3>AKHVAKH: добавить ключи</h3>" +
        "<p>Вставьте ссылку подписки из INCY (или ключи vless://, trojan://, ss://, по одному в строке).</p>" +
        "<form method='post'><textarea name='k' rows='8' style='width:100%'></textarea><br><br>" +
        "<button style='font-size:20px;padding:10px 24px'>Отправить на планшет</button></form></body></html>"

    override fun serve(s: IHTTPSession): Response {
        if (s.method == Method.POST) {
            s.parseBody(HashMap())
            cb(s.parms["k"] ?: "")
            return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8",
                "<meta charset='utf-8'><h2>Готово. Можно закрыть страницу.</h2>")
        }
        return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", page)
    }
}

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var root: FrameLayout
    private lateinit var vpn: LinearLayout
    private lateinit var about: TextView
    private lateinit var list: LinearLayout
    private lateinit var info: TextView
    private var full: View? = null
    private var fullCb: WebChromeClient.CustomViewCallback? = null
    private var server: PairServer? = null
    private var links = listOf<String>()
    private var sel = 0
    private var page = 0
    private val prefs by lazy { getSharedPreferences("k", MODE_PRIVATE) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun btn(text: String, size: Float = 16f, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(Color.WHITE)
        gravity = Gravity.CENTER; setPadding(dp(8), dp(14), dp(8), dp(14))
        isFocusable = true; isClickable = true
        setOnClickListener { onClick() }
        setOnFocusChangeListener { v, f -> v.setBackgroundColor(if (f) 0xFF2A4BFF.toInt() else 0) }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        root = FrameLayout(this).apply { setBackgroundColor(0xFF0B1020.toInt()) }
        val row = LinearLayout(this)
        val side = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(6), dp(12), dp(6), dp(6))
            setBackgroundColor(0xFF111832.toInt())
        }
        val body = FrameLayout(this)
        row.addView(side, LinearLayout.LayoutParams(dp(120), -1))
        row.addView(body, LinearLayout.LayoutParams(0, -1, 1f))
        root.addView(row, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)

        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            webViewClient = WebViewClient()
            webChromeClient = object : WebChromeClient() {
                override fun onShowCustomView(v: View, c: CustomViewCallback) {
                    if (full != null) { c.onCustomViewHidden(); return }
                    full = v; fullCb = c
                    root.addView(v, FrameLayout.LayoutParams(-1, -1))
                    window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                        View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                }
                override fun onHideCustomView() {
                    full?.let { root.removeView(it) }
                    full = null; fullCb?.onCustomViewHidden()
                    window.decorView.systemUiVisibility = 0
                }
            }
            loadUrl("https://m.youtube.com")
        }
        body.addView(web, FrameLayout.LayoutParams(-1, -1))

        vpn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(16), dp(24), dp(16)) }
        vpn.addView(TextView(this).apply { text = "VPN"; textSize = 28f; setTextColor(Color.WHITE) })
        info = TextView(this).apply { textSize = 16f; setTextColor(0xFF9FB0FF.toInt()); setPadding(0, dp(8), 0, dp(8)) }
        vpn.addView(info)
        val actions = LinearLayout(this)
        actions.addView(btn("+ Добавить ключ") { addKey() }.apply { setBackgroundColor(0xFF1C2A66.toInt()) })
        actions.addView(btn("Подключить") {
            Toast.makeText(this@MainActivity, "Подключение будет добавлено на этапе 2", Toast.LENGTH_LONG).show()
        }.apply { setBackgroundColor(0xFF0B7A3E.toInt()) })
        vpn.addView(actions)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        vpn.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(-1, 0, 1f))
        body.addView(vpn, FrameLayout.LayoutParams(-1, -1))

        about = TextView(this).apply {
            text = "AKHVAKH Media & VPN\nВерсия 0.1 (этап 1: YouTube и импорт ключей)"
            textSize = 18f; setTextColor(Color.WHITE); setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        body.addView(about, FrameLayout.LayoutParams(-1, -1))

        val names = listOf("YouTube", "VPN", "О приложении")
        names.forEachIndexed { i, n -> side.addView(btn(n) { nav(i) }) }
        links = (prefs.getString("links", "") ?: "").lines().filter { it.isNotBlank() }
        render(); nav(0)
    }

    private fun nav(i: Int) {
        page = i
        web.visibility = if (i == 0) View.VISIBLE else View.GONE
        vpn.visibility = if (i == 1) View.VISIBLE else View.GONE
        about.visibility = if (i == 2) View.VISIBLE else View.GONE
    }

    private fun render() {
        info.text = if (links.isEmpty()) "Ключей нет. Нажмите «Добавить ключ»." else "Загружено серверов: ${links.size}"
        list.removeAllViews()
        links.forEachIndexed { i, l ->
            list.addView(btn((if (i == sel) "● " else "○ ") + name(l), 17f) { sel = i; render() }.apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
            })
        }
    }

    private fun name(l: String): String = try {
        if (l.startsWith("vmess://"))
            JSONObject(String(Base64.decode(l.substring(8), Base64.DEFAULT))).optString("ps", "vmess")
        else URLDecoder.decode(l.substringAfter('#', l.substringAfter("://").substringBefore('?').take(30)), "UTF-8")
    } catch (e: Exception) { l.take(30) }

    private fun decode(body: String): List<String> {
        val txt = if (body.contains("://")) body else try {
            String(Base64.decode(body.trim(), Base64.DEFAULT))
        } catch (e: Exception) { body }
        val re = Regex("^(vless|vmess|trojan|ss|hysteria2|hy2|tuic)://")
        return txt.lines().map { it.trim() }.filter { re.containsMatchIn(it) }
    }

    private fun importText(t: String) {
        Thread {
            val out = mutableListOf<String>()
            for (line in t.lines().map { it.trim() }.filter { it.isNotEmpty() }) {
                if (line.startsWith("http")) {
                    try {
                        val c = URL(line).openConnection()
                        c.setRequestProperty("User-Agent", "v2rayN/6.0")
                        out += decode(c.getInputStream().bufferedReader().readText())
                    } catch (e: Exception) { }
                } else out += decode(line)
            }
            runOnUiThread {
                if (out.isEmpty()) Toast.makeText(this, "Ключи не найдены", Toast.LENGTH_LONG).show()
                else {
                    links = out; sel = 0
                    prefs.edit().putString("links", out.joinToString("\n")).apply()
                    render()
                    Toast.makeText(this, "Загружено: ${out.size}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun localIp(): String = try {
        NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress ?: "?"
    } catch (e: Exception) { "?" }

    private fun qr(s: String): Bitmap {
        val n = 420
        val m = QRCodeWriter().encode(s, BarcodeFormat.QR_CODE, n, n)
        val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.RGB_565)
        for (x in 0 until n) for (y in 0 until n) bmp.setPixel(x, y, if (m[x, y]) Color.BLACK else Color.WHITE)
        return bmp
    }

    private fun addKey() {
        val url = "http://${localIp()}:8080"
        try {
            server?.stop()
            server = PairServer { t -> runOnUiThread { importText(t) } }.also { it.start() }
        } catch (e: Exception) { }
        val img = ImageView(this).apply { setImageBitmap(qr(url)); setPadding(dp(16), dp(16), dp(16), dp(16)) }
        AlertDialog.Builder(this)
            .setTitle("Наведите камеру телефона на QR")
            .setMessage("Телефон и планшет в одной сети (Wi-Fi или точка доступа). Откроется страница $url: вставьте туда ссылку подписки из INCY.")
            .setView(img)
            .setPositiveButton("Вставить из буфера") { _, _ ->
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                val t = cm.primaryClip?.getItemAt(0)?.text?.toString()
                if (t.isNullOrBlank()) Toast.makeText(this, "Буфер пуст", Toast.LENGTH_SHORT).show() else importText(t)
            }
            .setNegativeButton("Закрыть", null).show()
    }

    @Deprecated("old api")
    override fun onBackPressed() {
        when {
            full != null -> web.webChromeClient?.onHideCustomView()
            page == 0 && web.canGoBack() -> web.goBack()
            else -> super.onBackPressed()
        }
    }

    override fun onDestroy() { server?.stop(); super.onDestroy() }
}
