package com.yujing.yuvc.stream

/** 推流协议（测试页可选） */
enum class StreamProtocol(val label: String, val vlcHint: String) {
    HTTP_MJPEG(
        "HTTP (MJPEG)",
        "VLC：媒体 → 打开网络串流 → 粘贴 http://… 地址",
    ),
    RTSP_H264(
        "RTSP (H.264)",
        "VLC：媒体 → 打开网络串流 → 粘贴 rtsp://… 地址",
    ),
}
