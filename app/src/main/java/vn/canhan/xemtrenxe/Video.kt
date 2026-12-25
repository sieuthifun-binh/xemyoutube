package vn.canhan.xemtrenxe

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import org.json.JSONObject

data class Video(
    val id: String,
    val title: String,
    val channel: String,
    val thumb: String,
    val seconds: Long,
    val live: Boolean
) {
    val lengthText: String
        get() = when {
            live -> "TRỰC TIẾP"
            seconds >= 3600 -> "%d:%02d:%02d".format(seconds / 3600, (seconds / 60) % 60, seconds % 60)
            else -> "%d:%02d".format(seconds / 60, seconds % 60)
        }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("channel", channel)
        .put("thumb", thumb)
        .put("seconds", seconds)
        .put("live", live)

    fun toMediaItem(): MediaItem {
        val prefix = if (live) "live/" else "video/"
        val extras = Bundle().apply { putLong("seconds", seconds) }
        return MediaItem.Builder()
            .setMediaId(prefix + id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(channel)
                    .setArtworkUri(Uri.parse(thumb))
                    .setExtras(extras)
                    .build()
            )
            .build()
    }

    companion object {
        fun fromJson(o: JSONObject): Video = Video(
            id = o.getString("id"),
            title = o.optString("title"),
            channel = o.optString("channel"),
            thumb = o.optString("thumb"),
            seconds = o.optLong("seconds"),
            live = o.optBoolean("live")
        )
    }
}

fun MediaItem.playable(): MediaItem = buildUpon()
    .setUri("yt://$mediaId")
    .setMimeType(if (mediaId.startsWith("live/")) "application/x-mpegURL" else "application/dash+xml")
    .build()

fun MediaItem.toVideo(): Video = Video(
    id = mediaId.substringAfter('/'),
    title = mediaMetadata.title?.toString() ?: "",
    channel = mediaMetadata.artist?.toString() ?: "",
    thumb = mediaMetadata.artworkUri?.toString() ?: "",
    seconds = mediaMetadata.extras?.getLong("seconds") ?: 0L,
    live = mediaId.startsWith("live/")
)
