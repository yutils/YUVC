package com.yujing.uvc

import com.serenegiant.usb.UVCCamera

/**
 * 单路摄像头预览与取流参数。
 */
class YUVCCameraConfig {
    @JvmField
    var width: Int = 640

    @JvmField
    var height: Int = 480

    @JvmField
    var previewFormat: Int = UVCCamera.FRAME_FORMAT_MJPEG

    @JvmField
    var bandwidthFactor: Float = 0.5f

    @JvmField
    var encoderType: Int = 1

    @JvmField
    var frameOnly: Boolean = false

    @JvmField
    var mirrorMode: Int = 0

    fun setPreviewSize(width: Int, height: Int): YUVCCameraConfig {
        this.width = width
        this.height = height
        return this
    }

    companion object {
        @JvmStatic
        fun defaults(): YUVCCameraConfig = YUVCCameraConfig()
    }
}
