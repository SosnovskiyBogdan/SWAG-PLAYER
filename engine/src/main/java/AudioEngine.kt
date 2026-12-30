package com.bogdash.engine

import android.app.ActivityManager
import android.content.*
import android.net.Uri
import android.os.*
import androidx.media3.common.*
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import org.json.JSONArray

@androidx.media3.common.util.UnstableApi
class AudioEngine : MediaSessionService() {
    private lateinit var session: MediaSession
    private lateinit var player: ExoPlayer
    private val prefs by lazy { getSharedPreferences("resume", MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())
    private val checkpoint = object : Runnable {
        override fun run() {
            save()
            if (player.isPlaying) handler.postDelayed(this, 15000)
        }
    }
    private val powerChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = tune()
    }

    private fun profile(): Tuning {
        val am = getSystemService(ActivityManager::class.java)
        val mem = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
        return Tuning.select(am.isLowRamDevice || mem.lowMemory, am.memoryClass,
            mem.totalMem / 1048576, getSystemService(PowerManager::class.java).isPowerSaveMode)
    }

    private fun tune() {
        val us = profile().preloadUs
        player.setPreloadConfiguration(if (us == 0L) ExoPlayer.PreloadConfiguration.DEFAULT
            else ExoPlayer.PreloadConfiguration(us))
    }

    override fun onCreate() {
        super.onCreate()
        val config = profile()
        val load = DefaultLoadControl.Builder()
            .setBufferDurationsMs(3000, config.bufferMs, 250, 800)
            .setTargetBufferBytes(config.budgetMiB * 1048576).build()
        player = ExoPlayer.Builder(this, DefaultRenderersFactory(this).setEnableDecoderFallback(true))
            .setLoadControl(load)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        tune()
        registerReceiver(powerChanges, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        runCatching { restore() }.onFailure { android.util.Log.w("Player", "Queue unavailable", it) }
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                if (player.playWhenReady && player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.prepare()
                }
            }
            override fun onEvents(p: Player, events: Player.Events) {
                if (events.contains(Player.EVENT_TIMELINE_CHANGED)) {
                    val paths = JSONArray()
                    for (i in 0 until p.mediaItemCount) {
                        paths.put(p.getMediaItemAt(i).localConfiguration?.uri?.toString().orEmpty())
                    }
                    prefs.edit().putString("queue", paths.toString()).apply()
                }
                if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_POSITION_DISCONTINUITY,
                        Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_PLAYBACK_STATE_CHANGED)) {
                    handler.removeCallbacks(checkpoint)
                    checkpoint.run()
                }
            }
        })
        session = MediaSession.Builder(this, player).build()
    }

    private fun save() {
        if (player.mediaItemCount == 0) return
        val ended = player.playbackState == Player.STATE_ENDED
        prefs.edit().putInt("index", if (ended) 0 else player.currentMediaItemIndex)
            .putLong("position", if (ended) 0 else player.currentPosition.coerceAtLeast(0)).apply()
    }

    private fun restore() {
        val array = JSONArray(prefs.getString("queue", "[]"))
        if (array.length() == 0) return
        val paths = List(array.length()) { array.getString(it) }
        val allowed = contentResolver.persistedUriPermissions.filter { it.isReadPermission }
            .mapTo(hashSetOf()) { it.uri.toString() }
        val (index, resume) = restoredIndex(paths, allowed, prefs.getInt("index", 0)) ?: return
        val items = paths.filter { it in allowed }.map {
            val uri = Uri.parse(it)
            MediaItem.Builder().setUri(uri).setMediaId(uri.lastPathSegment?.substringAfterLast('/') ?: "Трек").build()
        }
        player.setMediaItems(items, index, if (resume) prefs.getLong("position", 0) else 0)
        // Keep checkpoint indices aligned after revoked grants are filtered out.
        prefs.edit().putString("queue", JSONArray(paths.filter { it in allowed }).toString())
            .putInt("index", index).putLong("position", player.currentPosition.coerceAtLeast(0)).apply()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        unregisterReceiver(powerChanges)
        handler.removeCallbacks(checkpoint)
        save()
        session.release()
        player.release()
        super.onDestroy()
    }
}
