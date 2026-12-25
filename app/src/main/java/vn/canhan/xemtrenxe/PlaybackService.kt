package vn.canhan.xemtrenxe

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        Settings.load(this)
        Library.load(this)

        val http = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setKeepPostFor302Redirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)

        // Cho phép fallback về bộ giải mã phần mềm khi phần cứng trên đầu ô tô không hỗ trợ profile
        val renderersFactory = DefaultRenderersFactory(this)
            .setEnableDecoderFallback(true)

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(YtDataSource.Factory(http)))
            .setSeekBackIncrementMs(SEEK_STEP_MS)
            .setSeekForwardIncrementMs(SEEK_STEP_MS)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        exoPlayer = player
        activePlayer = player

        applyQuality(player, Settings.maxVideoHeight.value)
        player.pauseAtEndOfMediaItems = !Settings.autoPlayNext.value
        player.addListener(Watcher(player))

        // Lắng nghe thay đổi cài đặt chất lượng & tự động phát kế tiếp theo thời gian thực
        serviceScope.launch {
            Settings.maxVideoHeight.collect { maxH ->
                applyQuality(player, maxH)
            }
        }
        serviceScope.launch {
            Settings.autoPlayNext.collect { autoNext ->
                player.pauseAtEndOfMediaItems = !autoNext
                if (autoNext) maybeQueueRelated(player)
            }
        }

        val launch = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        session = MediaSession.Builder(this, player)
            .setSessionActivity(launch)
            .setCallback(Callback())
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE_PLAY -> exoPlayer?.let { p ->
                if (p.isPlaying) p.pause() else {
                    if (p.mediaItemCount == 0) {
                        val fallback = Library.history.value.firstOrNull()
                            ?: Library.favorites.value.firstOrNull()
                        if (fallback != null) {
                            p.setMediaItem(fallback.toMediaItem().playable())
                        }
                    }
                    if (p.mediaItemCount > 0) {
                        p.prepare()
                        p.play()
                    }
                }
                CarWidgetProvider.updateAll(this)
            }
            ACTION_NEXT -> exoPlayer?.let { p ->
                if (p.hasNextMediaItem()) {
                    p.seekToNextMediaItem()
                    p.play()
                } else {
                    maybeQueueRelated(p, jumpImmediately = true)
                }
            }
            ACTION_PREV -> exoPlayer?.let { p ->
                if (p.currentPosition > 5_000L || !p.hasPreviousMediaItem()) {
                    p.seekTo(0L)
                } else {
                    p.seekToPreviousMediaItem()
                }
                p.play()
            }
            ACTION_SEEK_BACK -> exoPlayer?.seekBack()
            ACTION_SEEK_FWD -> exoPlayer?.seekForward()
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        serviceScope.cancel()
        session?.let {
            it.player.release()
            it.release()
        }
        exoPlayer = null
        activePlayer = null
        session = null
        CarWidgetProvider.updateAll(this)
        super.onDestroy()
    }

    private fun applyQuality(player: Player, maxHeight: Int) {
        val builder = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
        if (maxHeight > 0) {
            builder.setMaxVideoSize(Int.MAX_VALUE, maxHeight)
        } else {
            builder.clearVideoSizeConstraints()
        }
        player.trackSelectionParameters = builder.build()
    }

    /**
     * Khi bật tự động chuyển bài và đang ở gần cuối hàng đợi,
     * tự động lấy danh sách video liên quan từ YouTube để nối tiếp liên tục.
     */
    private fun maybeQueueRelated(player: ExoPlayer, jumpImmediately: Boolean = false) {
        if (!Settings.autoPlayNext.value && !jumpImmediately) return
        val current = player.currentMediaItem ?: return
        val remaining = player.mediaItemCount - 1 - player.currentMediaItemIndex
        if (!jumpImmediately && remaining > 1) return

        val currentId = current.toVideo().id
        val existingIds = buildSet {
            for (i in 0 until player.mediaItemCount) {
                add(player.getMediaItemAt(i).toVideo().id)
            }
        }

        serviceScope.launch {
            val related = withContext(Dispatchers.IO) {
                YouTube.cachedRelated(currentId).ifEmpty {
                    runCatching { YouTube.resolve(currentId).related }.getOrDefault(emptyList())
                }
            }
            val toAdd = related.filterNot { it.id in existingIds }.take(10)
            if (toAdd.isNotEmpty() && exoPlayer === player) {
                val beforeCount = player.mediaItemCount
                player.addMediaItems(toAdd.map { it.toMediaItem().playable() })
                if (jumpImmediately && beforeCount < player.mediaItemCount) {
                    player.seekTo(beforeCount, 0L)
                    player.prepare()
                    player.play()
                }
            }
        }
    }

    private inner class Callback : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(mediaItems.map { it.playable() }.toMutableList())

        @OptIn(UnstableApi::class)
        override fun onMediaButtonEvent(
            session: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            intent: Intent
        ): Boolean {
            val event = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
            }
            if (event != null && event.action == KeyEvent.ACTION_DOWN) {
                val p = exoPlayer ?: return super.onMediaButtonEvent(session, controllerInfo, intent)
                when (event.keyCode) {
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        p.seekForward()
                        return true
                    }
                    KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        p.seekBack()
                        return true
                    }
                    KeyEvent.KEYCODE_MEDIA_NEXT -> {
                        if (p.hasNextMediaItem()) {
                            p.seekToNextMediaItem()
                            p.play()
                        } else {
                            maybeQueueRelated(p, jumpImmediately = true)
                        }
                        return true
                    }
                    KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                        if (p.currentPosition > 5_000L || !p.hasPreviousMediaItem()) {
                            p.seekTo(0L)
                        } else {
                            p.seekToPreviousMediaItem()
                        }
                        p.play()
                        return true
                    }
                }
            }
            return super.onMediaButtonEvent(session, controllerInfo, intent)
        }
    }

    private inner class Watcher(private val player: ExoPlayer) : Player.Listener {
        private var retriedId: String? = null
        private var retriedAt: Long = 0L

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            mediaItem?.let { Library.addHistory(it.toVideo()) }
            maybeQueueRelated(player)
            CarWidgetProvider.updateAll(this@PlaybackService)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            CarWidgetProvider.updateAll(this@PlaybackService)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                maybeQueueRelated(player)
            } else if (playbackState == Player.STATE_ENDED && Settings.autoPlayNext.value) {
                if (player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.prepare()
                    player.play()
                } else {
                    maybeQueueRelated(player, jumpImmediately = true)
                }
            }
            CarWidgetProvider.updateAll(this@PlaybackService)
        }

        override fun onPlayerError(error: PlaybackException) {
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                player.seekToDefaultPosition()
                player.prepare()
                return
            }
            val id = player.currentMediaItem?.toVideo()?.id ?: return
            val now = SystemClock.elapsedRealtime()
            if (error.errorCode in 2000 until 3000) {
                if (id == retriedId && now - retriedAt < 60_000L) return
                retriedId = id
                retriedAt = now
                YouTube.forget(id)
                player.prepare()
            }
        }
    }

    companion object {
        const val SEEK_STEP_MS = 10_000L
        const val ACTION_TOGGLE_PLAY = "vn.canhan.xemtrenxe.action.TOGGLE_PLAY"
        const val ACTION_NEXT = "vn.canhan.xemtrenxe.action.NEXT"
        const val ACTION_PREV = "vn.canhan.xemtrenxe.action.PREV"
        const val ACTION_SEEK_BACK = "vn.canhan.xemtrenxe.action.SEEK_BACK"
        const val ACTION_SEEK_FWD = "vn.canhan.xemtrenxe.action.SEEK_FWD"

        @Volatile
        var activePlayer: Player? = null
            private set
    }
}
