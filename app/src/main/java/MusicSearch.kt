package com.bogdash.swagplayer

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.*
import android.text.InputFilter
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.net.HttpURLConnection
import java.util.concurrent.Executors
import java.util.concurrent.Future

class MusicSearch : Activity() {
    private val pool = Executors.newFixedThreadPool(2)
    private val handler = Handler(Looper.getMainLooper())
    private var task: Future<*>? = null
    private var generation = 0
    private var connection: HttpURLConnection? = null
    private val cache = android.util.LruCache<String, List<Hit>>(16)
    private lateinit var input: EditText
    private lateinit var status: TextView
    private lateinit var list: ListView
    private lateinit var external: Button
    private var hits = emptyList<Hit>()
    private fun dp(n: Int) = (resources.displayMetrics.density * n).toInt()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xff101113.toInt())
        }
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            v.setPadding(b.left + dp(12), b.top, b.right + dp(12), b.bottom)
            insets
        }
        root.addView(Button(this).apply {
            text = "‹   SWAG PLAYER"
            setTextColor(0xffcafe54.toInt())
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { finish() }
        })
        input = EditText(this).apply {
            hint = "Трек, исполнитель или ссылка"
            setSingleLine()
            filters = arrayOf(InputFilter.LengthFilter(160))
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, action, event ->
                if (action == EditorInfo.IME_ACTION_SEARCH || event?.keyCode == KeyEvent.KEYCODE_ENTER) {
                    if (event == null || event.action == KeyEvent.ACTION_DOWN) {
                        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
                        search(true)
                    }
                    true
                } else false
            }
        }
        root.addView(input, -1, -2)
        status = TextView(this).apply {
            setTextColor(Color.LTGRAY)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        root.addView(status)
        list = ListView(this).apply {
            setOnItemClickListener { _, _, position, _ ->
                if (position in hits.indices) play(position)
            }
        }
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        external = Button(this).apply {
            text = "Открыть поиск в YouTube Music"
            isAllCaps = false
            setOnClickListener { open(Catalog.searchUrl(input.text.toString())) }
        }
        root.addView(external, -1, -2)
        input.setText(state?.getString("q").orEmpty())
        input.setSelection(input.length())
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) = search(false)
        })
        search(false)
        input.requestFocus()
    }

    private fun play(position: Int) {
        startActivity(Intent(this, OnlinePlayer::class.java).apply {
            putStringArrayListExtra("ids", ArrayList(hits.map { it.id }))
            putStringArrayListExtra("titles", ArrayList(hits.map { it.title.take(180) }))
            putExtra("index", position)
        })
    }

    private fun open(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        runCatching { startActivity(intent.setPackage("com.google.android.apps.youtube.music")) }
            .recoverCatching { startActivity(intent.setPackage(null)) }
            .onFailure { status.text = "Установи YouTube Music или браузер" }
    }

    private fun cancel() {
        generation++
        handler.removeCallbacksAndMessages(null)
        task?.cancel(true)
        connection?.let { old -> pool.execute { old.disconnect() } }
        connection = null
    }

    private fun search(now: Boolean) {
        cancel()
        val ticket = generation
        val q = Catalog.clean(input.text.toString())
        hits = emptyList()
        list.adapter = null
        external.isEnabled = q.isNotEmpty()
        val video = VideoLink.parse(q)
        if (video != null) {
            showHits(listOf(Hit(video, "Открыть трек", "YouTube · по ссылке")))
            external.text = "Открыть в YouTube Music"
            external.setOnClickListener { open(Catalog.watch(video)) }
            if (now) play(0)
            return
        }
        external.text = "Открыть поиск в YouTube Music"
        external.setOnClickListener { open(Catalog.searchUrl(q)) }
        if (q.startsWith("https://") || q.startsWith("http://")) {
            external.isEnabled = false
            status.text = "Вставь ссылку на отдельный трек YouTube или YouTube Music"
            return
        }
        if (q.length < 2) {
            status.text = "От двух символов запрос отправляется в YouTube Music. Можно вставить ссылку на трек."
            return
        }
        cache.get(q)?.let { showHits(it); return }
        status.text = "Ищем в YouTube Music…"
        handler.postDelayed({
            val conn = runCatching { Catalog.request(q) }.getOrNull()
            if (conn == null) {
                status.text = "Поиск недоступен. Открой запрос в YouTube Music."
                return@postDelayed
            }
            connection = conn
            task = pool.submit {
                val result = try { Catalog.fetch(conn, q) } catch (_: Exception) { null }
                    finally { conn.disconnect() }
                handler.post {
                    if (ticket != generation || isDestroyed) return@post
                    connection = null
                    if (result == null) status.text = "Каталог не ответил. Повтори поиск или открой запрос в YouTube Music."
                    else {
                        if (result.isNotEmpty()) cache.put(q, result)
                        showHits(result)
                    }
                }
            }
        }, if (now) 0L else 350L)
    }

    private fun showHits(rows: List<Hit>) {
        hits = rows
        status.text = if (rows.isEmpty()) "Нет треков. Попробуй другой запрос или открой полный поиск."
            else "Треки · ${rows.size}    /    Слушать здесь"
        list.adapter = object : ArrayAdapter<Hit>(this, android.R.layout.simple_list_item_2, android.R.id.text1, rows) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent)
                view.findViewById<TextView>(android.R.id.text1).text = rows[position].title
                view.findViewById<TextView>(android.R.id.text2).text = rows[position].detail
                return view
            }
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        out.putString("q", input.text.toString())
        super.onSaveInstanceState(out)
    }

    override fun onDestroy() {
        cancel()
        pool.shutdown()
        super.onDestroy()
    }
}
