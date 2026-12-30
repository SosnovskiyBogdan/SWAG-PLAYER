package com.bogdash.swagplayer

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.*
import android.webkit.*
import android.widget.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class OnlinePlayer : Activity() {
    private var web: WebView? = null
    private var index = 0
    private lateinit var ids: List<String>
    private lateinit var titles: List<String>
    private lateinit var title: TextView
    private lateinit var frame: FrameLayout
    private lateinit var previous: Button
    private lateinit var next: Button

    private fun dp(n: Int) = (resources.displayMetrics.density * n).toInt()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        ids = intent.getStringArrayListExtra("ids").orEmpty()
        titles = intent.getStringArrayListExtra("titles").orEmpty()
        index = state?.getInt("index") ?: intent.getIntExtra("index", 0)
        if (index !in ids.indices || !ids.all(VideoLink::valid)) {
            finish()
            return
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xff101113.toInt())
        }
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }
        fun button(label: String, action: () -> Unit) = Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action() }
        }
        val bar = LinearLayout(this)
        root.addView(bar, -1, -2)
        bar.addView(button("‹ Поиск") { finish() })
        title = TextView(this).apply {
            setTextColor(0xffcafe54.toInt())
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        bar.addView(title, LinearLayout.LayoutParams(0, -1, 1f))
        frame = FrameLayout(this)
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
        val controls = LinearLayout(this)
        root.addView(controls, -1, -2)
        previous = button("Назад") { if (index > 0) { index--; load() } }
        next = button("Далее") { if (index < ids.lastIndex) { index++; load() } }
        controls.addView(previous)
        controls.addView(button("YouTube Music ↗") { external(Uri.parse(Catalog.watch(ids[index]))) },
            LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(next)
        frame.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (web == null && active && frame.childCount == 0) load()
        }
    }

    private fun external(url: Uri) {
        if (url.scheme != "https") return
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, url)) }
            .onFailure { Toast.makeText(this, "Нет приложения для ссылки", Toast.LENGTH_SHORT).show() }
    }

    private fun release() {
        val old = web
        web = null
        frame.removeAllViews()
        old?.destroy()
    }

    private fun load() {
        title.text = titles.getOrNull(index) ?: "YouTube"
        previous.isEnabled = index > 0
        next.isEnabled = index < ids.lastIndex
        release()
        runCatching {
            require(frame.height >= dp(200) && frame.width >= dp(200))
            val view = WebView(this)
            web = view
            view.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                mediaPlaybackRequiresUserGesture = true
            }
            view.webChromeClient = WebChromeClient()
            view.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                    if (!r.isForMainFrame) return false
                    if (r.hasGesture()) external(r.url)
                    return true
                }
            }
            frame.addView(view, -1, -1)
            view.loadDataWithBaseURL("https://$packageName/", VideoLink.page(ids[index]), "text/html", "UTF-8", null)
        }.onFailure {
            release()
            frame.addView(TextView(this).apply {
                gravity = Gravity.CENTER
                text = "Плеер недоступен. Открой трек в YouTube Music."
            }, -1, -1)
        }
    }

    private var active = false
    override fun onStart() {
        super.onStart()
        active = true
        if (::frame.isInitialized && frame.width > 0) load()
    }
    override fun onStop() {
        active = false
        if (::frame.isInitialized) release()
        super.onStop()
    }
    override fun onSaveInstanceState(out: Bundle) {
        out.putInt("index", index)
        super.onSaveInstanceState(out)
    }
}
