package com.yujing.uvc

import com.serenegiant.usb.UVCCamera
import com.serenegiant.usbcameracommon.UVCCameraHandler
import com.serenegiant.widget.CameraViewInterface

/**
 * 单路摄像头组件（Java 侧字段名保持不变，便于旧代码访问）。
 */
class Assembly {
    @JvmField
    var yuvcListener: YUVCListener? = null

    @JvmField
    var bitmapYListener: BitmapListener? = null

    @JvmField
    var mHandler: UVCCameraHandler? = null

    @JvmField
    var mUVCCameraView: CameraViewInterface? = null

    /** productId，与历史 API 一致 */
    @JvmField
    var pId: Int = 0

    /**
     * vendorId；默认 -1 表示仅按 [pId] 匹配 USB 设备（旧行为）。
     */
    @JvmField
    var vendorId: Int = -1

    @JvmField
    var isOnPause: Boolean = false

    @JvmField
    var runSuccess: Boolean = false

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

    /** 无 TextureView，仅取流（由 YUVC 管理离屏 SurfaceTexture） */
    @JvmField
    var frameOnly: Boolean = false

    /** 0 正常 1 水平 2 垂直 3 双向 */
    @JvmField
    var mirrorMode: Int = 0

    fun getCameraKey(): CameraKey =
        if (vendorId < 0) CameraKey.legacy(pId) else CameraKey(vendorId, pId)

    fun applyConfig(config: YUVCCameraConfig?) {
        if (config == null) return
        width = config.width
        height = config.height
        previewFormat = config.previewFormat
        bandwidthFactor = config.bandwidthFactor
        encoderType = config.encoderType
        frameOnly = config.frameOnly
        mirrorMode = config.mirrorMode
    }
}
