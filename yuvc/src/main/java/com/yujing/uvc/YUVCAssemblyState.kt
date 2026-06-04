package com.yujing.uvc

/**
 * 单路摄像头只读状态快照。
 */
class YUVCAssemblyState @JvmOverloads constructor(
    @JvmField val key: CameraKey,
    @JvmField val runSuccess: Boolean,
    @JvmField val opened: Boolean,
    @JvmField val previewing: Boolean,
    @JvmField val recording: Boolean,
    @JvmField val previewWidth: Int,
    @JvmField val previewHeight: Int,
    @JvmField val previewFps: Float,
)
