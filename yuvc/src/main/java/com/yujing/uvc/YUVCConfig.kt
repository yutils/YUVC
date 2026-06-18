package com.yujing.uvc

import android.app.Activity
import android.content.Context
import androidx.appcompat.app.AppCompatActivity

/**
 * YUVC 全局可选项。默认与旧版行为一致。
 */
class YUVCConfig {
    private var context: Context? = null
    private var activity: AppCompatActivity? = null

    /** 断开时是否 Toast，默认 true（与旧版一致） */
    @JvmField
    var showDetachToast: Boolean = true

    @JvmField
    var deviceListener: YUVCDeviceListener? = null

    @JvmField
    var errorListener: YUVCErrorListener? = null

    /** 帧队列深度，默认 3 */
    @JvmField
    var frameQueueCapacity: Int = 3

    /** Bitmap 回调是否用 RenderScript，默认 false */
    @JvmField
    var useRenderScriptForBitmap: Boolean = false

    /** 拍照/录制结束后是否扫描进媒体库 */
    @JvmField
    var notifyMediaScanner: Boolean = true

    @JvmField
    var autoRestartIntervalMs: Int = 4000

    @JvmField
    var autoRestartMaxAttempts: Int = 1

    @JvmField
    var autoRestartOnlyWhenResumed: Boolean = false

    /**
     * 热插拔后自动为已注册且未连接的路由申请权限并恢复预览，默认 true。
     * 多 [YUVC] 实例各自独立；单实例内仅影响匹配到该物理设备的路由。
     */
    @JvmField
    var autoReconnectOnHotPlug: Boolean = true

    /**
     * USB 断开/拔出时是否将预览画面清为纯黑，默认 true（false 则保留最后一帧）。
     * 仅对绑定了 [com.serenegiant.widget.UVCCameraTextureView] 的路由生效。
     */
    @JvmField
    var clearPreviewOnDisconnect: Boolean = true

    /**
     * 预览 [com.serenegiant.widget.UVCCameraTextureView] 尺寸变化时自动 [YUVC.reStart]，
     * 避免横竖屏、分屏、窗口缩放后画面卡住。默认 true。
     */
    @JvmField
    var autoRestartOnLayoutChange: Boolean = true

    /** 布局变化触发重启的去抖间隔（毫秒），默认 300 */
    @JvmField
    var autoRestartOnLayoutChangeDebounceMs: Int = 300

    constructor()

    constructor(activity: AppCompatActivity?) {
        this.activity = activity
        this.context = activity
    }

    @JvmOverloads
    constructor(context: Context?) {
        this.context = context
    }

    fun getContext(): Context? = activity ?: context

    fun getActivity(): AppCompatActivity? = activity

    fun resolveActivity(): Activity? {
        activity?.let { return it }
        return context as? Activity
    }

    fun setContext(context: Context?): YUVCConfig {
        this.context = context
        return this
    }

    fun setActivity(activity: AppCompatActivity?): YUVCConfig {
        this.activity = activity
        this.context = activity
        return this
    }
}
