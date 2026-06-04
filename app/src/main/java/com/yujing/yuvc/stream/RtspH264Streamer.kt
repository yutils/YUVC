package com.yujing.yuvc.stream

import android.media.MediaCodec
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import com.pedro.common.ConnectChecker
import com.pedro.common.VideoCodec
import com.pedro.rtspserver.server.RtspServer
import com.yujing.yuvc.LanIpHelper
import java.nio.ByteBuffer

/**
 * 局域网 RTSP 服务（H.264），依赖 [RTSP-Server](https://github.com/pedroSG94/RTSP-Server)。
 */
@RequiresApi(Build.VERSION_CODES.LOLLIPOP)
class RtspH264Streamer(
    private val port: Int = 8554,
    private val width: Int = 640,
    private val height: Int = 480,
    private val fps: Int = 15,
    private val bitrate: Int = 1_200_000,
    private val connectChecker: ConnectChecker? = null,
) : UvcStreamPublisher {

    override val protocol = StreamProtocol.RTSP_H264

    private val tag = "RtspH264Streamer"
    private var rtspServer: RtspServer? = null
    private var encoder: Nv21H264Encoder? = null
    private var running = false

    private val checker = object : ConnectChecker {
        override fun onConnectionStarted(url: String) {
            connectChecker?.onConnectionStarted(url)
        }

        override fun onConnectionSuccess() {
            connectChecker?.onConnectionSuccess()
        }

        override fun onConnectionFailed(reason: String) {
            Log.w(tag, "RTSP failed: $reason")
            connectChecker?.onConnectionFailed(reason)
        }

        override fun onDisconnect() {
            connectChecker?.onDisconnect()
        }

        override fun onAuthError() {
            connectChecker?.onAuthError()
        }

        override fun onAuthSuccess() {
            connectChecker?.onAuthSuccess()
        }
    }

    override fun start(): StreamStartResult {
        val ip = LanIpHelper.getLanIpv4()
            ?: return StreamStartResult(false, "无法获取 WiFi IP")
        if (running) return StreamStartResult(true)

        val server = RtspServer(checker, port)
        server.setVideoCodec(VideoCodec.H264)
        server.setOnlyVideo(true)

        val enc = Nv21H264Encoder(
            width = width,
            height = height,
            fps = fps,
            bitrate = bitrate,
            onConfig = { sps, pps ->
                server.setVideoInfo(sps, pps, null)
            },
            onEncoded = { data, info ->
                val dupInfo = MediaCodec.BufferInfo()
                dupInfo.set(info.offset, info.size, info.presentationTimeUs, info.flags)
                server.sendVideo(data, dupInfo)
            },
        )
        if (!enc.start()) {
            return StreamStartResult(false, "H.264 编码器初始化失败")
        }
        try {
            server.startServer()
        } catch (e: Exception) {
            enc.stop()
            Log.e(tag, "startServer", e)
            return StreamStartResult(false, "RTSP 服务启动失败：${e.message}")
        }

        rtspServer = server
        encoder = enc
        running = true
        return StreamStartResult(true)
    }

    override fun stop() {
        running = false
        encoder?.stop()
        encoder = null
        try {
            rtspServer?.stopServer()
        } catch (e: Exception) {
            Log.w(tag, "stopServer", e)
        }
        rtspServer = null
    }

    override fun isRunning(): Boolean = running

    override fun currentUrl(): String? {
        val ip = rtspServer?.serverIp?.takeIf { it.isNotBlank() && it != "0.0.0.0" }
            ?: LanIpHelper.getLanIpv4()
            ?: return null
        return "rtsp://$ip:$port"
    }

    override fun onNv21Frame(nv21: ByteArray) {
        if (!running) return
        encoder?.encode(nv21)
    }
}
