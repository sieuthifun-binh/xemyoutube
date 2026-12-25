package vn.canhan.xemtrenxe

import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

object YouTube {
    private const val KEEP_MS = 10_800_000L
    private val cache = ConcurrentHashMap<String, Resolved>()

    class Resolved(
        val video: Video,
        val mpd: String?,
        val hls: String?,
        val related: List<Video> = emptyList()
    ) {
        val at: Long = System.currentTimeMillis()
    }

    class SearchSession(query: String) {
        private val extractor = ServiceList.YouTube.getSearchExtractor(query, listOf("videos"), "")
        private var started = false
        private var next: Page? = null

        val hasMore: Boolean
            get() = !started || next != null

        fun load(): List<Video> {
            val page = if (!started) {
                extractor.fetchPage()
                extractor.initialPage
            } else {
                val n = next ?: return emptyList()
                extractor.getPage(n)
            }
            started = true
            next = if (page.hasNextPage()) page.nextPage else null
            return page.items.filterIsInstance<StreamInfoItem>().mapNotNull { runCatching { toVideo(it) }.getOrNull() }
        }
    }

    fun forget(id: String) {
        cache.remove(id)
    }

    fun cachedRelated(id: String): List<Video> = cache[id]?.related.orEmpty()

    fun idFromText(text: String): String? {
        val url = Regex("https?://\\S+").find(text)?.value ?: return null
        return runCatching {
            ServiceList.YouTube.streamLHFactory.fromUrl(url).id
        }.getOrNull()
    }

    @Synchronized
    fun resolve(id: String): Resolved {
        cache[id]?.let { if (System.currentTimeMillis() - it.at < KEEP_MS) return it }
        val info = try {
            StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$id")
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("Không lấy được video: ${e.message}", e)
        }

        val live = info.streamType == StreamType.LIVE_STREAM ||
            info.streamType == StreamType.AUDIO_LIVE_STREAM
        val video = Video(
            id = id,
            title = info.name ?: "",
            channel = info.uploaderName ?: "",
            thumb = thumbnail(id),
            seconds = info.duration.coerceAtLeast(0L),
            live = live
        )

        val related = info.relatedItems
            .filterIsInstance<StreamInfoItem>()
            .mapNotNull { runCatching { toVideo(it) }.getOrNull() }
            .filter { it.id != id && !it.live }
            .distinctBy { it.id }
            .take(15)

        val resolved = if (live) {
            val hls = info.hlsUrl?.takeIf { it.isNotBlank() }
                ?: throw IOException("Buổi phát trực tiếp này chưa xem được")
            Resolved(video, null, hls, related)
        } else {
            val v = Mpd.pickVideo(info.videoOnlyStreams.mapNotNull { toTrack(it) })
            val a = Mpd.pickAudio(originalAudio(info.audioStreams).mapNotNull { toTrack(it) })
            if (v.isEmpty() || a.isEmpty()) {
                throw IOException("Video này không có định dạng phù hợp")
            }
            Resolved(video, Mpd.build(v, a, info.duration * 1000L), null, related)
        }

        if (cache.size > 30) cache.clear()
        cache[id] = resolved
        return resolved
    }

    private fun originalAudio(list: List<AudioStream>): List<AudioStream> =
        list.filter { it.audioTrackType == AudioTrackType.ORIGINAL }
            .ifEmpty { list.filter { it.audioTrackType == null } }
            .ifEmpty { list }

    private fun toTrack(s: VideoStream): Track? {
        if (s.deliveryMethod != DeliveryMethod.PROGRESSIVE_HTTP || !s.isUrl) return null
        val mime = s.format?.mimeType ?: return null
        return Track(
            id = "v${s.itag}",
            url = s.content,
            mime = mime,
            codec = s.codec ?: "",
            bitrate = s.bitrate,
            initStart = s.initStart,
            initEnd = s.initEnd,
            indexStart = s.indexStart,
            indexEnd = s.indexEnd,
            width = s.width,
            height = s.height,
            fps = s.fps
        )
    }

    private fun toTrack(s: AudioStream): Track? {
        if (s.deliveryMethod != DeliveryMethod.PROGRESSIVE_HTTP || !s.isUrl) return null
        val codec = s.codec ?: ""
        val mime = if (codec.startsWith("opus")) "audio/webm" else "audio/mp4"
        return Track(
            id = "a${s.itag}",
            url = s.content,
            mime = mime,
            codec = codec,
            bitrate = s.bitrate,
            initStart = s.initStart,
            initEnd = s.initEnd,
            indexStart = s.indexStart,
            indexEnd = s.indexEnd,
            sampleRate = s.itagItem?.sampleRate ?: 0
        )
    }

    private fun toVideo(item: StreamInfoItem): Video {
        val id = ServiceList.YouTube.streamLHFactory.fromUrl(item.url).id
        val live = item.streamType == StreamType.LIVE_STREAM ||
            item.streamType == StreamType.AUDIO_LIVE_STREAM
        return Video(
            id = id,
            title = item.name ?: "",
            channel = item.uploaderName ?: "",
            thumb = thumbnail(id),
            seconds = item.duration.coerceAtLeast(0L),
            live = live
        )
    }

    private fun thumbnail(id: String) = "https://i.ytimg.com/vi/$id/mqdefault.jpg"
}
