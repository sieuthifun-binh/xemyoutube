package vn.canhan.xemtrenxe

data class Track(
    val id: String,
    val url: String,
    val mime: String,
    val codec: String,
    val bitrate: Int,
    val initStart: Int,
    val initEnd: Int,
    val indexStart: Int,
    val indexEnd: Int,
    val width: Int = 0,
    val height: Int = 0,
    val fps: Int = 0,
    val sampleRate: Int = 0
) {
    val indexed: Boolean
        get() = initEnd > initStart && indexEnd > indexStart && codec.isNotBlank()
}
