package vn.canhan.xemtrenxe

import java.util.Locale

object Mpd {
    fun pickVideo(all: List<Track>, maxHeight: Int = 1080): List<Track> {
        val ok = all.filter { it.indexed && minOf(it.width, it.height) <= maxHeight }
        for (prefix in listOf("avc1", "vp9", "vp09.00", "av01")) {
            val set = ok.filter { it.codec.startsWith(prefix) }
            if (set.isNotEmpty()) return set.distinctBy { it.id }
        }
        return emptyList()
    }

    fun pickAudio(all: List<Track>): List<Track> {
        val ok = all.filter { it.indexed }
        val aac = ok.filter { it.codec.startsWith("mp4a") }
            .ifEmpty { ok.filter { it.codec.startsWith("opus") } }
        return aac.sortedByDescending { it.bitrate }.take(1)
    }

    fun build(video: List<Track>, audio: List<Track>, durationMs: Long): String {
        require(audio.isNotEmpty() || video.isNotEmpty()) { "Không có luồng nào" }
        val sec = String.format(Locale.ROOT, "%.3f", durationMs / 1000.0)
        return buildString {
            append("""<?xml version="1.0" encoding="UTF-8"?>""")
            append("""<MPD xmlns="urn:mpeg:dash:schema:mpd:2011" type="static" """)
            append("""profiles="urn:mpeg:dash:profile:isoff-on-demand:2011" """)
            append("""minBufferTime="PT1.5S" mediaPresentationDuration="PT${sec}S"><Period>""")
            set(this, 0, "video", video)
            set(this, 1, "audio", audio)
            append("</Period></MPD>")
        }
    }

    private fun set(sb: StringBuilder, id: Int, type: String, tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val mime = esc(tracks[0].mime)
        sb.append("""<AdaptationSet id="$id" contentType="$type" mimeType="$mime" subsegmentAlignment="true">""")
        for (t in tracks) {
            val bw = t.bitrate.coerceAtLeast(1)
            sb.append("""<Representation id="${esc(t.id)}" codecs="${esc(t.codec)}" bandwidth="$bw"""")
            if (t.width > 0 && t.height > 0) sb.append(""" width="${t.width}" height="${t.height}"""")
            if (t.fps > 0) sb.append(""" frameRate="${t.fps}"""")
            if (t.sampleRate > 0) sb.append(""" audioSamplingRate="${t.sampleRate}"""")
            sb.append("><BaseURL>${esc(t.url)}</BaseURL>")
            sb.append("""<SegmentBase indexRange="${t.indexStart}-${t.indexEnd}">""")
            sb.append("""<Initialization range="${t.initStart}-${t.initEnd}"/></SegmentBase></Representation>""")
        }
        sb.append("</AdaptationSet>")
    }

    private fun esc(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
