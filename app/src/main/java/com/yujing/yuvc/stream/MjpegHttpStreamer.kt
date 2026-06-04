package com.yujing.yuvc.stream

import android.graphics.Bitmap
import com.yujing.yuvc.LanIpHelper
import com.yujing.yuvc.MjpegHttpStreamServer
import java.io.ByteArrayOutputStream

class MjpegHttpStreamer(
    private val port: Int = 8088,
    private val path: String = "/stream",
    private val jpegQuality: Int = 72,
    private val minFrameIntervalMs: Long = 50L,
) : UvcStreamPublisher {

    override val protocol = StreamProtocol.HTTP_MJPEG

    private var server: MjpegHttpStreamServer? = null
    private var lastPushMs = 0L
    private val jpegBuffer = ByteArrayOutputStream(256 * 1024)

    override fun start(): StreamStartResult {
        if (LanIpHelper.getLanIpv4() == null) {
            return StreamStartResult(false, "无法获取 WiFi IP")
        }
        val s = MjpegHttpStreamServer(port, path)
        if (!s.start()) {
            return StreamStartResult(false, "HTTP 服务启动失败（端口 $port）")
        }
        server = s
        lastPushMs = 0L
        return StreamStartResult(true)
    }

    override fun stop() {
        server?.stop()
        server = null
    }

    override fun isRunning(): Boolean = server?.isRunning() == true

    override fun currentUrl(): String? = server?.streamUrl

    override fun onBitmapFrame(bitmap: Bitmap) {
        val s = server ?: return
        val now = System.currentTimeMillis()
        if (now - lastPushMs < minFrameIntervalMs) return
        lastPushMs = now
        val jpeg = bitmapToJpeg(bitmap) ?: return
        s.updateFrame(jpeg)
    }

    private fun bitmapToJpeg(bitmap: Bitmap): ByteArray? {
        return try {
            jpegBuffer.reset()
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, jpegBuffer)) {
                return null
            }
            jpegBuffer.toByteArray()
        } catch (_: Exception) {
            null
        }
    }
}
