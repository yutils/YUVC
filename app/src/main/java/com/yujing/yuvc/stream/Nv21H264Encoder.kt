package com.yujing.yuvc.stream

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import java.nio.ByteBuffer

/**
 * NV21 → H.264（AVC），输出 Annex-B 或 MediaCodec 原始输出供 RTSP 发送。
 */
@RequiresApi(Build.VERSION_CODES.LOLLIPOP)
class Nv21H264Encoder(
    private val width: Int,
    private val height: Int,
    private val fps: Int = 15,
    private val bitrate: Int = 1_200_000,
    private val onConfig: (sps: ByteBuffer, pps: ByteBuffer?) -> Unit,
    private val onEncoded: (data: ByteBuffer, info: MediaCodec.BufferInfo) -> Unit,
) {
    private val tag = "Nv21H264Encoder"
    private var codec: MediaCodec? = null
    private val bufferInfo = MediaCodec.BufferInfo()
    private val nv12 = ByteArray(width * height * 3 / 2)
    private var colorFormat = MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
    private var started = false
    private var frameIndex = 0L

    fun start(): Boolean {
        if (started) return true
        return try {
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height)
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat)
            format.setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            format.setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                format.setInteger(
                    MediaFormat.KEY_BITRATE_MODE,
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR,
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                format.setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
            }
            val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            c.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            c.start()
            codec = c
            started = true
            true
        } catch (e: Exception) {
            Log.e(tag, "start failed", e)
            false
        }
    }

    fun stop() {
        started = false
        try {
            codec?.stop()
        } catch (_: Exception) {
        }
        try {
            codec?.release()
        } catch (_: Exception) {
        }
        codec = null
    }

    fun encode(nv21: ByteArray) {
        val c = codec ?: return
        // 防御：切换分辨率过程中可能短暂出现旧尺寸帧；若与编码器声明的宽高不一致则丢弃，
        // 避免 nv21ToNv12 越界写入（CameraWidth=960/H=540 时拷贝 518400 字节会越界）
        val expected = width * height * 3 / 2
        if (nv21.size != expected) return
        nv21ToNv12(nv21, nv12, width, height)
        val ptsUs = frameIndex * 1_000_000L / fps
        frameIndex++

        var inputIndex = c.dequeueInputBuffer(TIMEOUT_US)
        if (inputIndex >= 0) {
            val inBuf = c.getInputBuffer(inputIndex) ?: return
            inBuf.clear()
            val size = width * height * 3 / 2
            inBuf.put(nv12, 0, size)
            c.queueInputBuffer(inputIndex, 0, size, ptsUs, 0)
        }
        drain(c)
    }

    private fun drain(c: MediaCodec) {
        while (true) {
            val outIndex = c.dequeueOutputBuffer(bufferInfo, 0)
            when {
                outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> return
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val fmt = c.outputFormat
                    val sps = fmt.getByteBuffer("csd-0")
                    val pps = fmt.getByteBuffer("csd-1")
                    if (sps != null) {
                        onConfig(sps.duplicate(), pps?.duplicate())
                    }
                }

                outIndex >= 0 -> {
                    if (bufferInfo.size > 0) {
                        val out = c.getOutputBuffer(outIndex) ?: continue
                        val copy = ByteArray(bufferInfo.size)
                        out.position(bufferInfo.offset)
                        out.limit(bufferInfo.offset + bufferInfo.size)
                        out.get(copy)
                        val bb = ByteBuffer.wrap(copy)
                        val infoCopy = MediaCodec.BufferInfo()
                        infoCopy.set(0, copy.size, bufferInfo.presentationTimeUs, bufferInfo.flags)
                        onEncoded(bb, infoCopy)
                    }
                    c.releaseOutputBuffer(outIndex, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
                }
            }
        }
    }

    private fun nv21ToNv12(nv21: ByteArray, nv12: ByteArray, w: Int, h: Int) {
        val ySize = w * h
        System.arraycopy(nv21, 0, nv12, 0, ySize)
        var src = ySize
        var dst = ySize
        while (src < nv21.size - 1) {
            nv12[dst] = nv21[src + 1]
            nv12[dst + 1] = nv21[src]
            src += 2
            dst += 2
        }
    }

    companion object {
        private const val TIMEOUT_US = 10_000L

        fun pickColorFormat(): Int {
            val mime = MediaFormat.MIMETYPE_VIDEO_AVC
            val num = MediaCodecList.getCodecCount()
            for (i in 0 until num) {
                val info = MediaCodecList.getCodecInfoAt(i)
                if (!info.isEncoder) continue
                val caps = try {
                    info.getCapabilitiesForType(mime)
                } catch (_: Exception) {
                    continue
                }
                for (fmt in caps.colorFormats) {
                    if (fmt == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar ||
                        fmt == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
                    ) {
                        return fmt
                    }
                }
            }
            return MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
        }
    }

    init {
        colorFormat = pickColorFormat()
    }
}
