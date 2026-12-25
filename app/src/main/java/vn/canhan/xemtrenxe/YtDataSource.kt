package vn.canhan.xemtrenxe

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@OptIn(UnstableApi::class)
class YtDataSource(private val http: HttpDataSource) : DataSource {
    private var current: DataSource = http

    class Factory(private val http: HttpDataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = YtDataSource(http.createDataSource())
    }

    override fun addTransferListener(transferListener: TransferListener) {
        http.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        if (uri.scheme != "yt") {
            current = http
            return http.open(decorate(dataSpec))
        }
        val id = uri.lastPathSegment ?: throw IOException("Thiếu mã video")
        val resolved = YouTube.resolve(id)
        resolved.mpd?.let { mpd ->
            current = ByteArrayDataSource(mpd.toByteArray(Charsets.UTF_8))
            return current.open(dataSpec)
        }
        current = http
        return http.open(decorate(dataSpec.withUri(Uri.parse(resolved.hls))))
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        current.read(buffer, offset, length)

    override fun getUri(): Uri? = current.uri

    override fun getResponseHeaders(): Map<String, List<String>> = current.responseHeaders

    override fun close() {
        current.close()
    }

    private fun decorate(dataSpec: DataSpec): DataSpec {
        val url = dataSpec.uri.toString()
        val headers = HashMap(dataSpec.httpRequestHeaders)
        if (dataSpec.uri.path != "/videoplayback") {
            headers["User-Agent"] = USER_AGENT
            return dataSpec.buildUpon().setHttpRequestHeaders(headers).build()
        }
        headers["User-Agent"] = if (YoutubeParsingHelper.isVisionOsStreamingUrl(url)) {
            YoutubeParsingHelper.getVisionOsUserAgent(null)
        } else {
            USER_AGENT
        }
        return dataSpec.buildUpon()
            .setUri(Uri.parse("$url&rn=${counter.incrementAndGet()}"))
            .setHttpMethod(DataSpec.HTTP_METHOD_POST)
            .setHttpBody(byteArrayOf(0x78, 0x00))
            .setHttpRequestHeaders(headers)
            .build()
    }

    companion object {
        val counter = AtomicInteger()
    }
}
