package com.yujing.uvc

import com.serenegiant.usb.UVCCamera
import com.serenegiant.usbcameracommon.UVCCameraHandler
import com.serenegiant.widget.CameraViewInterface
import com.serenegiant.widget.UVCCameraTextureView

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

    /**
     * 最近一次成功连接时的 [android.hardware.usb.UsbDevice.getDeviceName]。
     * 用于同型号多路 / 热插拔后把物理设备重新挂回原来的路由，不影响其他路。
     */
    @JvmField
    var boundDeviceName: String? = null

    /** 当前连接中的 deviceId；-1 表示未连接。断开时清零，重连时由库重新绑定。 */
    @JvmField
    var boundDeviceId: Int = -1

    /** 物理断开后续等重插，不依赖 isOpened（close 为异步，isOpened 可能短暂仍为 true） */
    @JvmField
    var awaitingReconnect: Boolean = false

    /** 业务层 Surface 回调，由 [YUVC.setCameraViewCallback] 设置 */
    @JvmField
    var viewCallback: CameraViewInterface.Callback? = null

    /** 预览 Surface 变更防抖代次（库内部使用，仅最后一次生效） */
    internal var surfaceResumeGeneration: Int = 0

    /** 已挂载预览 Surface 监听的视图实例（库内部使用） */
    internal var wiredPreviewSurfaceView: UVCCameraTextureView? = null

    internal var previewWillReleaseListener: UVCCameraTextureView.OnPreviewSurfaceWillReleaseListener? = null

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
