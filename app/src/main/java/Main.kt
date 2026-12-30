package com.bogdash.swagplayer

import android.app.*
import android.content.*
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import androidx.core.content.FileProvider
import androidx.media3.common.*
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.bogdash.engine.AudioEngine
import java.io.File
import kotlin.concurrent.thread

class Main : Activity(), Player.Listener {
    private var player: MediaController? = null
    private lateinit var titleView: TextView
    private lateinit var details: TextView
    private lateinit var play: Button
    private lateinit var updates: Button
    private lateinit var seek: SeekBar
    private var ready: File? = null
    private var pending = emptyList<Uri>()
    private val lime = 0xffcafe54.toInt()
    private val dark = 0xff101113.toInt()
    private val info by lazy { packageManager.getPackageInfo(packageName, 0) }
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun message(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val config = resources.configuration
        val compact = config.screenHeightDp < 700 || config.fontScale > 1.25f
        val margin = dp(maxOf(if (config.screenWidthDp < 370) 12 else 24, (config.screenWidthDp - 480) / 2))
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(margin, dp(18), margin, dp(18))
        }
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(dark)
            addView(column)
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
                val types = androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                    androidx.core.view.WindowInsetsCompat.Type.displayCutout()
                val bars = insets.getInsets(types)
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        })
        fun label(value: String, size: Int, ink: Int) = TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(ink)
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(6))
            column.addView(this)
        }
        fun action(parent: LinearLayout, value: String, bright: Boolean = false, click: () -> Unit) =
            Button(this).apply {
                text = value
                isAllCaps = false
                setPadding(dp(4), 0, dp(4), 0)
                maxLines = 1
                setAutoSizeTextTypeUniformWithConfiguration(11, 16, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
                setTextColor(if (bright) dark else Color.WHITE)
                background = GradientDrawable().apply {
                    cornerRadius = dp(28).toFloat()
                    setColor(if (bright) lime else 0xff25272b.toInt())
                }
                setOnClickListener { click() }
                parent.addView(this, LinearLayout.LayoutParams(
                    if (parent == column) -1 else 0, dp(56), if (parent == column) 0f else 1f
                ).apply { setMargins(dp(4), dp(6), dp(4), dp(6)) })
            }
        label("SWAG   /   PLAYER", 15, lime).letterSpacing = .16f
        action(column, "Поиск в YouTube Music") { startActivity(Intent(this, MusicSearch::class.java)) }
        column.addView(ImageView(this).apply { setImageResource(R.drawable.icon) }, dp(if (compact) 84 else 168), dp(if (compact) 84 else 168))
        titleView = label("Твоя музыка", 26, Color.WHITE).apply {
            maxLines = 2
            setTypeface(null, Typeface.BOLD)
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        details = label("Выбери один или несколько треков", 14, Color.LTGRAY)
        seek = SeekBar(this).apply {
            max = 1000
            contentDescription = "Позиция в треке"
            progressTintList = android.content.res.ColorStateList.valueOf(lime)
            thumbTintList = progressTintList
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onProgressChanged(bar: SeekBar, value: Int, user: Boolean) {}
                override fun onStopTrackingTouch(bar: SeekBar) {
                    player?.let { if (it.duration > 0) it.seekTo(it.duration * bar.progress / 1000) }
                }
            })
            column.addView(this, -1, dp(52))
        }
        val row = LinearLayout(this)
        column.addView(row, -1, -2)
        action(row, "Назад") { player?.seekToPrevious() }
        play = action(row, "Старт", true) {
            val p = player
            if (p == null || p.mediaItemCount == 0) pick()
            else if (p.playWhenReady && p.playbackState != Player.STATE_ENDED) p.pause()
            else {
                if (p.playbackState == Player.STATE_ENDED) p.seekToDefaultPosition(0)
                if (p.playbackState == Player.STATE_IDLE) p.prepare()
                p.play()
            }
        }
        action(row, "Далее") { player?.seekToNextMediaItem() }
        action(column, "Очередь") {
            val p = player
            if (p == null || p.mediaItemCount == 0) message("Сначала выбери музыку")
            else {
                val tracks = Array(p.mediaItemCount) { i ->
                    val item = p.getMediaItemAt(i)
                    "${i + 1}   ${item.mediaMetadata.title ?: item.mediaId}"
                }
                AlertDialog.Builder(this).setTitle("Очередь · ${tracks.size}")
                    .setSingleChoiceItems(tracks, p.currentMediaItemIndex) { dialog, index ->
                        dialog.dismiss()
                        if (index < p.mediaItemCount) {
                            p.seekToDefaultPosition(index)
                            if (p.playbackState == Player.STATE_IDLE) p.prepare()
                            p.play()
                        }
                    }.show()
            }
        }
        action(column, "Открыть музыку") { pick() }
        updates = action(column, "Проверить обновления") { checkUpdate(false) }
        label("Версия ${info.versionName}", 12, Color.GRAY)
        val prefs = getPreferences(0)
        if (System.currentTimeMillis() - prefs.getLong("check", 0) > 21600000L) {
            prefs.edit().putLong("check", System.currentTimeMillis()).apply()
            checkUpdate(true)
        }
        try {
            connectPlayer()
        } catch (error: RuntimeException) {
            android.util.Log.e("SWAG", "Media session initialization failed", error)
            details.text = "Плеер недоступен. Проверь обновления"
        }
    }

    private fun connectPlayer() {
        val future = MediaController.Builder(this, SessionToken(this, ComponentName(this, AudioEngine::class.java))).buildAsync()
        future.addListener({
            if (!isDestroyed && !isFinishing) runCatching {
                player = future.get().also { it.addListener(this) }
                openPending()
                refresh()
            }.onFailure { message("Ошибка подключения к плееру") }
        }, androidx.core.content.ContextCompat.getMainExecutor(this))
        release = { MediaController.releaseFuture(future) }
    }

    private var release: () -> Unit = {}
    private var visible = false
    override fun onStart() {
        super.onStart()
        visible = true
        refresh()
    }
    override fun onStop() {
        visible = false
        seek.removeCallbacks(tick)
        super.onStop()
    }
    override fun onEvents(player: Player, events: Player.Events) = refresh()
    private fun refresh() {
        seek.removeCallbacks(tick)
        if (visible) tick.run()
    }
    private val tick = object : Runnable {
        override fun run() {
            render()
            if (visible && player?.isPlaying == true) seek.postDelayed(this, 500)
        }
    }
    private fun render() {
        val p = player ?: return
        if (p.mediaItemCount == 0) return
        titleView.text = p.mediaMetadata.title ?: p.currentMediaItem?.mediaId
        play.text = if (p.playWhenReady && p.playbackState != Player.STATE_ENDED) "Пауза" else "Старт"
        fun time(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)
        val length = p.duration.coerceAtLeast(0)
        details.text = "${p.currentMediaItemIndex + 1} / ${p.mediaItemCount}     •     ${time(p.currentPosition)}  —  ${time(length)}"
        seek.isEnabled = length > 0 && p.isCurrentMediaItemSeekable
        if (!seek.isPressed && length > 0) seek.progress = (p.currentPosition * 1000 / length).toInt()
    }
    override fun onPlayerError(error: PlaybackException) { message("Не удалось прочитать трек") }
    override fun onDestroy() {
        seek.removeCallbacks(tick)
        player?.removeListener(this)
        release()
        super.onDestroy()
    }
    private fun pick() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "audio/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }, 1)
    }
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request == 2 && packageManager.canRequestPackageInstalls()) ready?.let { install(it) }
        if (request != 1 || result != RESULT_OK || data == null) return
        pending = data.clipData?.let { clip -> List(clip.itemCount) { clip.getItemAt(it).uri } }
            ?: listOfNotNull(data.data)
        openPending()
    }
    private fun openPending() {
        val p = player ?: return
        if (pending.isEmpty()) return
        val selected = pending
        val resolver = applicationContext.contentResolver
        thread {
            selected.forEach { uri ->
                runCatching { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            }
        }
        p.setMediaItems(selected.map {
            MediaItem.Builder().setUri(it).setMediaId(it.lastPathSegment?.substringAfterLast('/') ?: "Трек").build()
        })
        pending = emptyList()
        p.prepare()
        p.play()
    }

    private fun <T> work(silent: Boolean, task: () -> T, done: (T) -> Unit) {
        updates.isEnabled = false
        thread {
            val result = runCatching(task)
            runOnUiThread {
                if (!isDestroyed && !isFinishing) {
                    updates.isEnabled = true
                    updates.text = "Проверить обновления"
                    result.onSuccess(done).onFailure { if (!silent) message("Обновление недоступно. Проверь сеть и выпуск на GitHub") }
                }
            }
        }
    }
    private fun checkUpdate(auto: Boolean) {
        if (!auto) updates.text = "Проверяем…"
        work(auto, { Updates.latest(info.code()) }) { update ->
            if (update == null) {
                if (!auto) message("Установлена последняя версия")
            } else AlertDialog.Builder(this).setTitle("Доступна сборка №${update.code}")
                .setMessage("Скачать обновление SWAG PLAYER и проверить его подпись?")
                .setNegativeButton("Позже", null)
                .setPositiveButton("Скачать") { _, _ ->
                    updates.text = "Загрузка и проверка…"
                    work(false, { Updates.download(applicationContext, update) }, ::install)
                }.show()
        }
    }
    private fun install(file: File) {
        ready = file
        runCatching {
            if (!packageManager.canRequestPackageInstalls()) {
                startActivityForResult(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")), 2)
            } else {
                val uri = FileProvider.getUriForFile(this, "$packageName.updates", file)
                startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            }
        }.onFailure { message("Не удалось открыть установщик Android") }
    }
}
