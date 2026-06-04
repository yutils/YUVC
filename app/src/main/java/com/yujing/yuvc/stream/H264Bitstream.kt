package com.yujing.yuvc.stream

import java.nio.ByteBuffer

/**
 * MediaCodec H.264 输出多为 AVCC（长度前缀 NAL）。
 * pedro RTSP [H264Packet] 按 Annex B（0x00000001 + NAL）分片 RTP；整帧 AVCC 会导致 UDP「Message too long」。
 */
internal object H264Bitstream {

    private val startCode4 = byteArrayOf(0, 0, 0, 1)

    /** 按分辨率估算码率（bps），1080p@15fps 约 3.8Mbps */
    fun estimateBitrate(width: Int, height: Int, fps: Int): Int {
        val raw = width * height * fps / 8
        return raw.coerceIn(800_000, 6_000_000)
    }

    /** 从 csd-0 / csd-1 取出裸 SPS/PPS（无起始码）供 [com.pedro.rtspserver.server.RtspServer.setVideoInfo] */
    fun extractConfigNal(buffer: ByteBuffer): ByteArray {
        val dup = buffer.duplicate()
        val raw = ByteArray(dup.remaining())
        dup.get(raw)
        return stripStartCode(raw)
    }

    /**
     * 将一帧编码数据拆成多条 Annex B NAL（每条含 0x00000001），供逐条 sendVideo。
     */
    fun splitAccessUnitToAnnexBNals(data: ByteArray): List<ByteArray> {
        if (data.isEmpty()) return emptyList()
        return if (looksLikeAnnexB(data)) {
            splitAnnexB(data)
        } else {
            splitAvcc(data)
        }
    }

    fun isKeyframeNal(nalWithStartCode: ByteArray): Boolean {
        val nal = stripStartCode(nalWithStartCode)
        if (nal.isEmpty()) return false
        val type = nal[0].toInt() and 0x1F
        return type == 5 // IDR
    }

    private fun looksLikeAnnexB(data: ByteArray): Boolean {
        if (data.size < 4) return false
        return data[0] == 0.toByte() && data[1] == 0.toByte() &&
                (data[2] == 1.toByte() || (data[2] == 0.toByte() && data[3] == 1.toByte()))
    }

    private fun splitAvcc(avcc: ByteArray): List<ByteArray> {
        val out = ArrayList<ByteArray>(4)
        var offset = 0
        while (offset + 4 <= avcc.size) {
            val len = readBe32(avcc, offset)
            offset += 4
            if (len <= 0 || offset + len > avcc.size) break
            val nal = ByteArray(4 + len)
            System.arraycopy(startCode4, 0, nal, 0, 4)
            System.arraycopy(avcc, offset, nal, 4, len)
            out.add(nal)
            offset += len
        }
        return out
    }

    private fun splitAnnexB(annexB: ByteArray): List<ByteArray> {
        val starts = findStartCodeOffsets(annexB)
        if (starts.isEmpty()) return emptyList()
        val out = ArrayList<ByteArray>(starts.size)
        for (i in starts.indices) {
            val begin = starts[i]
            val end = if (i + 1 < starts.size) starts[i + 1] else annexB.size
            if (end > begin) out.add(annexB.copyOfRange(begin, end))
        }
        return out
    }

    private fun findStartCodeOffsets(data: ByteArray): List<Int> {
        val list = ArrayList<Int>(4)
        var i = 0
        while (i < data.size - 3) {
            if (data[i] == 0.toByte() && data[i + 1] == 0.toByte()) {
                when {
                    i + 3 < data.size && data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte() -> {
                        list.add(i)
                        i += 4
                        continue
                    }

                    data[i + 2] == 1.toByte() -> {
                        list.add(i)
                        i += 3
                        continue
                    }
                }
            }
            i++
        }
        return list
    }

    private fun stripStartCode(data: ByteArray): ByteArray {
        if (!looksLikeAnnexB(data)) return data
        val starts = findStartCodeOffsets(data)
        if (starts.isEmpty()) return data
        val begin = starts[0]
        val scSize = startCodeSizeAt(data, begin)
        return data.copyOfRange(begin + scSize, data.size)
    }

    private fun startCodeSizeAt(data: ByteArray, offset: Int): Int {
        return if (offset + 3 < data.size &&
            data[offset] == 0.toByte() && data[offset + 1] == 0.toByte() &&
            data[offset + 2] == 0.toByte() && data[offset + 3] == 1.toByte()
        ) 4 else 3
    }

    private fun readBe32(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0xFF) shl 24) or
                ((data[offset + 1].toInt() and 0xFF) shl 16) or
                ((data[offset + 2].toInt() and 0xFF) shl 8) or
                (data[offset + 3].toInt() and 0xFF)
    }
}
