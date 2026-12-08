package dz.archive.inventory

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.Color
import android.view.View
import android.util.Log
import java.net.HttpURLConnection
import java.net.URL
import java.net.Inet4Address
import java.net.NetworkInterface

class MainActivity : Activity() {

    private lateinit var web: WebView
    private lateinit var info: TextView
    private lateinit var retryButton: Button
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var activityClosed = false
    @Volatile private var pageLoaded = false
    private var attempts = 0

    private val checkRunnable = object : Runnable {
        override fun run() = checkServer()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }

        info = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.BLACK)
            setPadding(18, 16, 18, 16)
            text = "جاري تشغيل خادم الأرشيف...\nيرجى الانتظار."
        }
        root.addView(info, LinearLayout.LayoutParams(-1, -2))

        retryButton = Button(this).apply {
            text = "إعادة المحاولة"
            visibility = View.GONE
            setOnClickListener {
                attempts = 0
                pageLoaded = false
                web.visibility = View.GONE
                info.text = "جاري إعادة تشغيل الاتصال بالخادم..."
                startArchiveService()
                handler.removeCallbacks(checkRunnable)
                handler.post(checkRunnable)
            }
        }
        root.addView(retryButton, LinearLayout.LayoutParams(-1, -2))

        web = WebView(this).apply {
            setBackgroundColor(Color.WHITE)
            visibility = View.GONE
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.allowContentAccess = true
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (!activityClosed && url != null && url.startsWith("http://127.0.0.1:8080")) {
                        pageLoaded = true
                        retryButton.visibility = View.GONE
                        info.text = "الأرشيف يعمل.\nعنوان المزامنة للحواسيب المتصلة بنقطة اتصال الهاتف:\n" +
                            localAddresses().joinToString("\n") { "http://$it:8080" }
                        web.visibility = View.VISIBLE
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    super.onReceivedError(view, request, error)
                    if (request?.isForMainFrame == true && !activityClosed) {
                        info.text = "تعذر تحميل صفحة الأرشيف.\n${error?.description ?: "خطأ في WebView"}"
                        retryButton.visibility = View.VISIBLE
                    }
                }
            }
        }
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        startArchiveService()
        handler.postDelayed(checkRunnable, 500)
    }

    private fun startArchiveService() {
        try {
            val intent = Intent(this, ArchiveServerService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        } catch (e: Exception) {
            Log.e("ArchiveMainActivity", "Service start failed", e)
            info.text = "تعذر تشغيل خادم الأرشيف:\n${e.message ?: "خطأ غير معروف"}"
            retryButton.visibility = View.VISIBLE
        }
    }

    private fun checkServer() {
        if (activityClosed || pageLoaded) return
        attempts++

        Thread {
            var ready = false
            var errorMessage = ""
            var connection: HttpURLConnection? = null
            try {
                connection = URL("http://127.0.0.1:8080/api/status")
                    .openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.connectTimeout = 2500
                connection.readTimeout = 2500
                ready = connection.responseCode == 200
            } catch (e: Exception) {
                errorMessage = e.message ?: "الخادم لم يبدأ بعد"
            } finally {
                connection?.disconnect()
            }

            handler.post {
                if (activityClosed || pageLoaded) return@post
                if (ready) {
                    info.text = "تم تشغيل الخادم. جارٍ فتح الأرشيف..."
                    retryButton.visibility = View.GONE
                    web.loadUrl("http://127.0.0.1:8080/")
                } else if (attempts < 25) {
                    info.text = "جاري انتظار خادم الأرشيف...\nالمحاولة $attempts من 25"
                    handler.postDelayed(checkRunnable, 1200)
                } else {
                    info.text = "لم يبدأ خادم الأرشيف بعد.\nتفاصيل الاتصال: $errorMessage\n\nتحقق من ملفات التطبيق ثم اضغط إعادة المحاولة."
                    retryButton.visibility = View.VISIBLE
                }
            }
        }.start()
    }

    private fun localAddresses(): List<String> {
        val result = linkedSetOf<String>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val networkInterface = interfaces.nextElement()
                if (!networkInterface.isUp || networkInterface.isLoopback) continue
                val addresses = networkInterface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val address = addresses.nextElement()
                    if (address is Inet4Address && !address.isLoopbackAddress && !address.isLinkLocalAddress) {
                        result.add(address.hostAddress ?: "")
                    }
                }
            }
        } catch (e: Exception) {
            Log.w("ArchiveMainActivity", "Could not list local addresses", e)
        }
        result.remove("")
        if (result.isEmpty()) result.add("192.168.43.1")
        return result.toList()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        activityClosed = true
        handler.removeCallbacksAndMessages(null)
        if (::web.isInitialized) {
            web.stopLoading()
            web.destroy()
        }
        super.onDestroy()
    }
}
