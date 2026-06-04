package com.yujing.yuvc.stream

import android.graphics.Bitmap

/** UVC 网络推流抽象（HTTP / RTSP） */
interface UvcStreamPublisher {
    val protocol: StreamProtocol

    fun start(): StreamStartResult

    fun stop()

    fun isRunning(): Boolean

    fun currentUrl(): String?

    /** HTTP MJPEG：推送 JPEG 帧 */
    fun onBitmapFrame(bitmap: Bitmap) {}

    /** RTSP H.264：推送 NV21 帧 */
    fun onNv21Frame(nv21: ByteArray) {}
}

data class StreamStartResult(
    val ok: Boolean,
    val message: String? = null,
)
