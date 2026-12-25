package vn.canhan.xemtrenxe

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.core.content.ContextCompat

class CarWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        Settings.load(context)
        Library.load(context)
        WeatherService.init(context)
        WeatherService.refresh(context, force = false)
        for (id in appWidgetIds) {
            appWidgetManager.updateAppWidget(id, buildRemoteViews(context))
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        Settings.load(context)
        Library.load(context)
        when (intent.action) {
            ACTION_WIDGET_PLAY -> {
                val player = PlaybackService.activePlayer
                if (player != null) {
                    if (player.isPlaying) player.pause() else {
                        player.prepare()
                        player.play()
                    }
                    updateAll(context)
                } else {
                    val hasHistory = Library.history.value.isNotEmpty() || Library.favorites.value.isNotEmpty()
                    if (hasHistory) {
                        val svc = Intent(context, PlaybackService::class.java)
                            .setAction(PlaybackService.ACTION_TOGGLE_PLAY)
                        runCatching { ContextCompat.startForegroundService(context, svc) }
                            .onFailure { openApp(context) }
                    } else {
                        openApp(context)
                    }
                }
            }
            ACTION_WIDGET_NEXT -> {
                val player = PlaybackService.activePlayer
                if (player != null) {
                    if (player.hasNextMediaItem()) {
                        player.seekToNextMediaItem()
                        player.play()
                    } else {
                        val svc = Intent(context, PlaybackService::class.java)
                            .setAction(PlaybackService.ACTION_NEXT)
                        runCatching { context.startService(svc) }
                    }
                    updateAll(context)
                } else {
                    openApp(context)
                }
            }
            ACTION_WIDGET_PREV -> {
                val player = PlaybackService.activePlayer
                if (player != null) {
                    if (player.currentPosition > 5_000L || !player.hasPreviousMediaItem()) {
                        player.seekTo(0L)
                    } else {
                        player.seekToPreviousMediaItem()
                    }
                    player.play()
                    updateAll(context)
                } else {
                    openApp(context)
                }
            }
            ACTION_WIDGET_REFRESH_WEATHER -> {
                WeatherService.refresh(context, force = true)
                updateAll(context)
            }
        }
    }

    private fun openApp(context: Context) {
        val launch = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        context.startActivity(launch)
    }

    companion object {
        private const val ACTION_WIDGET_PLAY = "vn.canhan.xemtrenxe.widget.PLAY"
        private const val ACTION_WIDGET_NEXT = "vn.canhan.xemtrenxe.widget.NEXT"
        private const val ACTION_WIDGET_PREV = "vn.canhan.xemtrenxe.widget.PREV"
        private const val ACTION_WIDGET_REFRESH_WEATHER = "vn.canhan.xemtrenxe.widget.WEATHER"

        fun updateAll(context: Context) {
            val appCtx = context.applicationContext
            val manager = AppWidgetManager.getInstance(appCtx) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(appCtx, CarWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val views = buildRemoteViews(appCtx)
            for (id in ids) {
                manager.updateAppWidget(id, views)
            }
        }

        private fun buildRemoteViews(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_car)

            // Thời tiết
            val weather = WeatherService.state.value
            if (weather != null) {
                views.setTextViewText(R.id.widget_temp, "${weather.icon} ${weather.tempC}°C")
                views.setTextViewText(
                    R.id.widget_weather_desc,
                    "${weather.description} · ${weather.locationName}"
                )
            } else {
                views.setTextViewText(R.id.widget_temp, "--°C")
                views.setTextViewText(R.id.widget_weather_desc, context.getString(R.string.weather_loading))
            }

            // Trạng thái đang phát
            val player = PlaybackService.activePlayer
            val title = player?.currentMediaItem?.mediaMetadata?.title?.toString()
            val playing = player?.isPlaying == true
            views.setTextViewText(
                R.id.widget_now_playing,
                if (!title.isNullOrBlank()) title else context.getString(R.string.widget_idle)
            )
            views.setImageViewResource(
                R.id.widget_play,
                if (playing) R.drawable.ic_pause else R.drawable.ic_play
            )

            // Gán sự kiện bấm
            val openMain = PendingIntent.getActivity(
                context,
                100,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val openVoice = PendingIntent.getActivity(
                context,
                101,
                Intent(context, MainActivity::class.java).apply {
                    action = MainActivity.ACTION_VOICE_SEARCH
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            views.setOnClickPendingIntent(R.id.widget_clock_box, openMain)
            views.setOnClickPendingIntent(R.id.widget_now_playing, openMain)
            views.setOnClickPendingIntent(R.id.widget_mic, openVoice)
            views.setOnClickPendingIntent(R.id.widget_weather_box, broadcastIntent(context, ACTION_WIDGET_REFRESH_WEATHER, 102))
            views.setOnClickPendingIntent(R.id.widget_prev, broadcastIntent(context, ACTION_WIDGET_PREV, 103))
            views.setOnClickPendingIntent(R.id.widget_play, broadcastIntent(context, ACTION_WIDGET_PLAY, 104))
            views.setOnClickPendingIntent(R.id.widget_next, broadcastIntent(context, ACTION_WIDGET_NEXT, 105))

            return views
        }

        private fun broadcastIntent(context: Context, action: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, CarWidgetProvider::class.java).setAction(action)
            return PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
