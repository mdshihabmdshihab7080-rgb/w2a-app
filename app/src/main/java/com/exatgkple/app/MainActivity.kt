package com.exatgkple.app

import android.Manifest
import android.app.Activity
import android.app.DownloadManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Uri
import android.os.*
import android.view.View
import android.view.WindowManager
import android.webkit.*
import android.widget.FrameLayout
import android.widget.Toast

class MainActivity : Activity() {
    lateinit var wv: WebView
    var fileCb: ValueCallback<Array<Uri>>? = null
    var onRes: ((Boolean) -> Unit)? = null

    fun ask(p: Array<String>, cb: (Boolean) -> Unit) {
        val miss = p.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (miss.isEmpty()) { cb(true); return }
        onRes = cb
        requestPermissions(miss.toTypedArray(), 1)
    }

    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, g: IntArray) {
        super.onRequestPermissionsResult(c, p, g)
        val ok = g.isNotEmpty() && g.all { it == PackageManager.PERMISSION_GRANTED }
        onRes?.invoke(ok)
        onRes = null
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = Color.parseColor("#ff7a3d")
        if (!true) window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)

        val root = FrameLayout(this)
        wv = WebView(this)
        root.addView(wv)
        val sp = View(this)
        sp.setBackgroundColor(Color.parseColor("#ff7a3d"))
        root.addView(sp)
        setContentView(root)
        Handler(Looper.getMainLooper()).postDelayed({ root.removeView(sp) }, 1500L)

        val s = wv.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.setGeolocationEnabled(true)  // ✅ GEO LOCATION ENABLE
        s.allowFileAccess = true
        s.allowContentAccess = true
        s.setAllowFileAccessFromFileURLs(true)
        s.setAllowUniversalAccessFromFileURLs(true)
        s.mediaPlaybackRequiresUserGesture = false
        wv.addJavascriptInterface(Bridge(), "Android")

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                if (r.url.toString().startsWith("file:///android_asset/")) return false
                try { startActivity(Intent(Intent.ACTION_VIEW, r.url)) } catch (e: Exception) {}
                return true
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            // ✅ CAMERA / MICROPHONE PERMISSION
            override fun onPermissionRequest(r: PermissionRequest) {
                runOnUiThread {
                    val need = ArrayList<String>()
                    for (x in r.resources) {
                        if (x == PermissionRequest.RESOURCE_VIDEO_CAPTURE) need.add(Manifest.permission.CAMERA)
                        if (x == PermissionRequest.RESOURCE_AUDIO_CAPTURE) need.add(Manifest.permission.RECORD_AUDIO)
                    }
                    if (need.isEmpty()) {
                        r.grant(r.resources)
                    } else {
                        ask(need.toTypedArray()) { ok ->
                            if (ok) r.grant(r.resources) else r.deny()
                        }
                    }
                }
            }

            // ✅ GEOLOCATION PERMISSION
            override fun onGeolocationPermissionsShowPrompt(o: String, cb: GeolocationPermissions.Callback) {
                ask(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) { ok ->
                    cb.invoke(o, ok, false)
                }
            }

            // ✅ FILE CHOOSER
            override fun onShowFileChooser(w: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                fileCb?.onReceiveValue(null)
                fileCb = cb
                return try {
                    startActivityForResult(p.createIntent(), 7)
                    true
                } catch (e: Exception) {
                    fileCb = null
                    false
                }
            }
        }

        if (true) wv.setDownloadListener { u, ua, cd, mt, len ->
            try {
                val q = DownloadManager.Request(Uri.parse(u))
                q.setMimeType(mt)
                q.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                q.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, URLUtil.guessFileName(u, cd, mt))
                (getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(q)
            } catch (e: Exception) {
                Toast.makeText(this, "Download not supported", Toast.LENGTH_SHORT).show()
            }
        }

        wv.loadUrl("file:///android_asset/www/index.html")
    }

    override fun onActivityResult(rc: Int, res: Int, d: Intent?) {
        if (rc == 7) {
            fileCb?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, d))
            fileCb = null
        }
    }

    override fun onBackPressed() {
        if (wv.canGoBack()) wv.goBack() else super.onBackPressed()
    }

    inner class Bridge {
        @JavascriptInterface fun vibrate(ms: Int) {
            try { (getSystemService(Context.VIBRATOR_SERVICE) as Vibrator).vibrate(ms.toLong()) } catch (e: Exception) {}
        }
        @JavascriptInterface fun share(t: String) {
            runOnUiThread {
                val i = Intent(Intent.ACTION_SEND)
                i.type = "text/plain"
                i.putExtra(Intent.EXTRA_TEXT, t)
                startActivity(Intent.createChooser(i, null))
            }
        }
        @JavascriptInterface fun isOnline(): Boolean {
            return try {
                val n = (getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).activeNetworkInfo
                n != null && n.isConnected
            } catch (e: Exception) { false }
        }
        @JavascriptInterface fun toast(m: String) {
            runOnUiThread { Toast.makeText(this@MainActivity, m, Toast.LENGTH_SHORT).show() }
        }
        @JavascriptInterface fun notify(t: String, m: String) {
            runOnUiThread {
                val go = {
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    nm.createNotificationChannel(NotificationChannel("w2a", "App", NotificationManager.IMPORTANCE_DEFAULT))
                    nm.notify(1, Notification.Builder(this@MainActivity, "w2a")
                        .setContentTitle(t).setContentText(m)
                        .setSmallIcon(android.R.drawable.ic_dialog_info).build())
                }
                if (Build.VERSION.SDK_INT >= 33) ask(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) { ok -> if (ok) go() } else go()
            }
        }
    }
}
