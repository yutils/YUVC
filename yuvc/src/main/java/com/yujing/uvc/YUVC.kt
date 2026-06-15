package com.yujing.uvc

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.hardware.usb.UsbDevice
import android.media.MediaScannerConnection
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.serenegiant.glutils.IRendererCommon
import com.serenegiant.usb.DeviceFilter
import com.serenegiant.usb.Size
import com.serenegiant.usb.USBMonitor
import com.serenegiant.usb.UVCCamera
import com.serenegiant.usbcameracommon.AbstractUVCCameraHandler
import com.serenegiant.usbcameracommon.UVCCameraHandler
import com.serenegiant.widget.CameraViewInterface
import com.serenegiant.widget.UVCCameraTextureView
import com.yujing.uvc.Utils.nv21ToBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.milliseconds

/**
 * UVC 多路 USB 摄像头统一封装（基于 serenegiant/libuvc）。
 *
 * ## 职责
 * - 管理 [USBMonitor]：插拔、权限、连接
 * - 管理多路 [Assembly]：预览、取流、录制、拍照
 * - 将预览线程的 NV21 帧异步投递到协程，再回调 [YUVCListener] / [BitmapListener]
 *
 * ## 最简用法（与历史版本兼容）
 * ```kotlin
 * val yuvc = YUVC(activity)
 * yuvc.add(yuvc.usbDevice[0], textureView)
 * // 生命周期必须与 Activity 同步：
 * yuvc.onStart()   // onStart
 * yuvc.onStop()    // onStop
 * yuvc.onDestroy() // onDestroy
 * ```
 *
 * ## 设备标识
 * - 旧代码仅用 `productId`：使用 [CameraKey.legacy] 或 `add(pId, view)`
 * - 多路同型号摄像头：必须用 [CameraKey]（vendorId + productId），见 `add(vendorId, productId, ...)`
 *
 * ## 线程与回调
 * - USB 连接成功后，**打开预览 / initCamera** 在 **主线程** 执行（避免 TextureView ANR）
 * - [YUVCListener.result] / [BitmapListener.value] 在 **Default 协程** 中调用，**不要**在回调里直接改 UI
 * - 帧队列默认深度 3，满时 **丢弃最旧帧**（[YUVCConfig.frameQueueCapacity] 可改）
 *
 * ## 纯取流（无界面）
 * - [addFrameOnly]：`frameOnly=true`，内部用离屏 [SurfaceTexture] 拉流，无需 [UVCCameraTextureView]
 *
 * ## 生命周期注意
 * - [onStop] 会 `USBMonitor.unregister()`，之后需 [onStart] 或 [ensureUsbMonitorRegistered] 才能再申请权限
 * - [onDestroy] 释放所有 Handler、监视器，不可再使用同一实例
 *
 * 更多说明见模块根目录 `yuvc/README.md`。
 *
 * @author yujing 3373217@qq.com
 * @see YUVCConfig
 * @see YUVCCameraConfig
 * @see CameraKey
 */
class YUVC {

    /** 全局行为配置；构造后仍可修改其中字段（如 deviceListener、frameQueueCapacity） */
    @JvmField
    val config: YUVCConfig

    /** 主线程 Handler：无 Activity 时用于 [runOnUi] */
    private val mainHandler = Handler(Looper.getMainLooper())

    /** USB 插拔与权限监视器，在 [onDestroy] 中 destroy */
    private var mUSBMonitor: USBMonitor?

    /**
     * 已注册的路由列表（线程安全）。
     * Java 侧可直接遍历；修改内部字段后需注意与 [add] / [remove] 语义一致。
     */
    val assemblies: MutableList<Assembly> = CopyOnWriteArrayList()

    /** 帧处理与 autoRestart、拍照轮询等后台任务的作用域 */
    private val frameScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** 每路摄像头对应一个 [AssemblyFrameWorker]，key 为 [assemblyKeyOf] */
    private val frameWorkers = mutableMapOf<String, AssemblyFrameWorker>()

    /** [Assembly.frameOnly] 时使用的离屏 SurfaceTexture，key 同 frameWorkers */
    private val offscreenTextures = mutableMapOf<String, SurfaceTexture>()

    /** 录制回调业务监听器，key 为 [keyStr] */
    private val recordListeners = mutableMapOf<String, YUVCRecordListener>()

    /** 底层 Handler 录制状态回调，用于桥接到 [recordListeners] */
    private val recordCallbacks = mutableMapOf<String, AbstractUVCCameraHandler.CameraCallback>()

    /** 摄像头尚未 open 时排队等待的录制任务 */
    private val pendingRecords = mutableMapOf<String, PendingRecord>()

    private val pendingRecordJobs = mutableMapOf<String, Job>()

    /** 有预览拍照时轮询文件是否写入完成 */
    private val pendingPhotoJobs = mutableMapOf<String, Job>()

    /** 配合 [YUVCConfig.autoRestartOnlyWhenResumed] */
    private val activityResumed = AtomicBoolean(true)

    /** 某路正在重启中，忽略重复的 [reStart] 请求 */
    private val restartingKeys = ConcurrentHashMap<String, AtomicBoolean>()

    /** 某路预览 Surface 恢复进行中，与 [tryBeginSurfaceResume] 配对 */
    private val surfaceResumingKeys = ConcurrentHashMap<String, AtomicBoolean>()

    /** 分段录制中的路由；段间 stop 时不拆除 recordCallback */
    private val segmentRecordingKeys = mutableSetOf<String>()

    /** 恢复进行期间又有新的布局变更，完成后只再跑最后一次 */
    private val surfaceResumePendingKeys = ConcurrentHashMap<String, AtomicBoolean>()

    /** 预览 Surface 恢复 debounce 任务（按路由去重，只保留最后一次） */
    private val previewResumeRunnables = mutableMapOf<String, Runnable>()

    /**
     * 是否录制音轨，默认 false。
     * 双 USB 摄像头同时录制时建议保持 false，减轻编码与 IO 压力。
     */
    var recordAudioEnabled: Boolean = false
        set(value) {
            field = value
            assemblies.forEach { it.mHandler?.setRecordAudioEnabled(value) }
        }

    /**
     * 推荐：传入 [AppCompatActivity]，自动填充 [YUVCConfig]。
     * 等价于 `YUVC(YUVCConfig(activity))`。
     */
    @JvmOverloads
    constructor(activity: AppCompatActivity) : this(YUVCConfig(activity))

    /**
     * Context 解耦构造。
     * - 仅 Context：须保证 [YUVCConfig.setActivity] 在创建 Handler 前已设置，否则 [resolveActivity] 抛异常
     * - USB 权限弹窗、TextureView 预览均依赖 Activity
     */
    @JvmOverloads
    constructor(context: Context, config: YUVCConfig = YUVCConfig(context)) {
        this.config = config
        if (config.getContext() == null) {
            config.setContext(context)
        }
        mUSBMonitor = USBMonitor(requireContext(), mOnDeviceConnectListener)
    }

    constructor(config: YUVCConfig) {
        this.config = config
        mUSBMonitor = USBMonitor(requireContext(), mOnDeviceConnectListener)
    }

    /** 等待连接后自动 [startRecordingNow] 的参数 */
    private data class PendingRecord(val outputPath: String, val listener: YUVCRecordListener?)

    /**
     * 单路帧消费者：预览回调线程只 [offer]，在协程中 NV21→Bitmap 并回调监听器。
     *
     * - [offer] 使用 [Channel.trySend]，队列满时按 [BufferOverflow.DROP_OLDEST] 丢旧帧
     * - [lastNv21] 供 [captureStillFromLastFrame] 在无 TextureView 时保存 PNG
     */
    /** 帧数据 + 出生时的尺寸打包，避免 dispatchFrame 时被 setCameraConfig 改写 assembly 尺寸导致越界 */
    private data class Frame(val data: ByteArray, val width: Int, val height: Int) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false

            other as Frame

            if (width != other.width) return false
            if (height != other.height) return false
            if (!data.contentEquals(other.data)) return false

            return true
        }

        override fun hashCode(): Int {
            var result = width
            result = 31 * result + height
            result = 31 * result + data.contentHashCode()
            return result
        }
    }

    private inner class AssemblyFrameWorker(private val assembly: Assembly) {
        private val capacity = config.frameQueueCapacity.coerceAtLeast(1)
        private val channel = Channel<Frame>(
            capacity,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
        private var consumerJob: Job? = null

        /** 无预览视图时拍照取最后一帧 */
        @Volatile
        var lastNv21: ByteArray? = null

        /** lastNv21 对应的尺寸，拍照时用其反推实际宽高，避免与 assembly.width/height 不一致导致 nv21ToBitmap 越界 */
        @Volatile
        var lastNv21Width: Int = 0

        @Volatile
        var lastNv21Height: Int = 0

        fun start() {
            stop()
            consumerJob = frameScope.launch {
                for (frame in channel) {
                    if (!isActive) break
                    dispatchFrame(frame)
                }
            }
        }

        /** 预览回调线程调用，须尽快返回；队列满时丢弃最旧帧 */
        fun offer(nv21: ByteArray, width: Int, height: Int) {
            lastNv21 = nv21
            lastNv21Width = width
            lastNv21Height = height
            channel.trySend(Frame(nv21, width, height))
        }

        private fun dispatchFrame(frame: Frame) {
            assembly.yuvcListener?.result(frame.data)
            assembly.bitmapYListener?.let { listener ->
                val bitmap = if (config.useRenderScriptForBitmap) {
                    nv21ToBitmap(frame.data, frame.width, frame.height, requireContext())
                } else {
                    nv21ToBitmap(frame.data, frame.width, frame.height)
                }
                listener.value(bitmap)
            }
        }

        fun stop() {
            consumerJob?.cancel()
            consumerJob = null
            lastNv21 = null
            lastNv21Width = 0
            lastNv21Height = 0
            while (channel.tryReceive().isSuccess) { /* drain */
            }
        }
    }

    // region 添加摄像头（默认 API 保持不变）

    /**
     * 添加已配置好的 [Assembly]（Java 常用：手动 new Assembly 再 add）。
     * 若 [Assembly.getCameraKey] 已存在，仅更新监听与视图，不重复 init。
     */
    fun add(assembly: Assembly) {
        mergeOrAdd(assembly) { initCamera(it) }
    }

    fun add(vId: Int, pId: Int, mCameraView: UVCCameraTextureView?) {
        add(CameraKey(vId, pId), mCameraView, null, null, null)
    }

    fun add(vId: Int, pId: Int, mCameraView: UVCCameraTextureView?, yUvcListener: YUVCListener?) {
        add(CameraKey(vId, pId), mCameraView, yUvcListener, null, null)
    }

    fun add(vId: Int, pId: Int, mCameraView: UVCCameraTextureView?, width: Int, height: Int, bitmapYListener: BitmapListener?) {
        val cam = YUVCCameraConfig.defaults().setPreviewSize(width, height)
        add(CameraKey(vId, pId), mCameraView, null, bitmapYListener, cam)
    }

    fun add(usbDevice: UsbDevice, mCameraView: UVCCameraTextureView?) {
        add(CameraKey(usbDevice.vendorId, usbDevice.productId), mCameraView, null, null, null)
    }

    fun add(usbDevice: UsbDevice, mCameraView: UVCCameraTextureView?, yUvcListener: YUVCListener?) {
        add(CameraKey(usbDevice.vendorId, usbDevice.productId), mCameraView, yUvcListener, null, null)
    }

    fun add(usbDevice: UsbDevice, mCameraView: UVCCameraTextureView?, width: Int, height: Int, bitmapYListener: BitmapListener?) {
        val cam = YUVCCameraConfig.defaults().setPreviewSize(width, height)
        add(CameraKey(usbDevice.vendorId, usbDevice.productId), mCameraView, null, bitmapYListener, cam)
    }

    /** 指定 vendorId + productId，避免同型号多摄像头冲突 */
    @JvmOverloads
    fun add(
        vendorId: Int,
        productId: Int,
        mCameraView: UVCCameraTextureView?,
        yUvcListener: YUVCListener?,
        bitmapYListener: BitmapListener?,
        cameraConfig: YUVCCameraConfig?,
    ) {
        add(CameraKey(vendorId, productId), mCameraView, yUvcListener, bitmapYListener, cameraConfig)
    }

    /**
     * 无预览纯取流： [YUVCCameraConfig.frameOnly] = true，[mCameraView] 可为 null。
     */
    @JvmOverloads
    fun addFrameOnly(
        key: CameraKey,
        yUvcListener: YUVCListener?,
        bitmapYListener: BitmapListener? = null,
        cameraConfig: YUVCCameraConfig? = null,
    ) {
        val cfg = cameraConfig ?: YUVCCameraConfig.defaults()
        cfg.frameOnly = true
        add(key, null, yUvcListener, bitmapYListener, cfg)
    }

    @JvmOverloads
    fun add(
        key: CameraKey,
        mCameraView: UVCCameraTextureView?,
        yUvcListener: YUVCListener?,
        bitmapYListener: BitmapListener?,
        cameraConfig: YUVCCameraConfig?,
    ) {
        val assembly = Assembly()
        assembly.vendorId = key.vendorId
        assembly.pId = key.productId
        assembly.mUVCCameraView = mCameraView
        assembly.yuvcListener = yUvcListener
        assembly.bitmapYListener = bitmapYListener
        assembly.applyConfig(cameraConfig)
        mergeOrAdd(assembly) { initCamera(it) }
    }

    /** 已存在同 key 时更新监听与视图，否则初始化并加入列表 */
    private fun mergeOrAdd(assembly: Assembly, onNew: (Assembly) -> Unit) {
        val key = assembly.getCameraKey()
        val existing = findAssembly(key)
        if (existing != null) {
            existing.yuvcListener = assembly.yuvcListener
            existing.bitmapYListener = assembly.bitmapYListener
            if (assembly.mUVCCameraView != null) existing.mUVCCameraView = assembly.mUVCCameraView
            if (assembly.frameOnly) existing.frameOnly = true
            assembly.applyConfig(
                YUVCCameraConfig().apply {
                    width = assembly.width
                    height = assembly.height
                    previewFormat = assembly.previewFormat
                    bandwidthFactor = assembly.bandwidthFactor
                    encoderType = assembly.encoderType
                    frameOnly = assembly.frameOnly
                    mirrorMode = assembly.mirrorMode
                },
            )
            applyMirror(existing)
            installCameraViewCallbacks(existing)
            return
        }
        onNew(assembly)
        assemblies.add(assembly)
        installCameraViewCallbacks(assembly)
    }

    /** 设置预览视图的 Surface 回调（会与库内部回调合并，请勿再对 View 直接 [UVCCameraTextureView.setCallback]）。 */
    @JvmOverloads
    fun setCameraViewCallback(vId: Int, pId: Int, callback: CameraViewInterface.Callback?) {
        setCameraViewCallback(CameraKey(vId, pId), callback)
    }

    fun setCameraViewCallback(key: CameraKey, callback: CameraViewInterface.Callback?) {
        val assembly = findAssembly(key) ?: return
        assembly.viewCallback = callback
        installCameraViewCallbacks(assembly)
    }

    private fun installCameraViewCallbacks(assembly: Assembly) {
        attachPreviewSurfaceListener(assembly)
        val view = assembly.mUVCCameraView as? UVCCameraTextureView ?: return
        val userCallback = assembly.viewCallback
        view.setCallback(object : CameraViewInterface.Callback {
            override fun onSurfaceCreated(view: CameraViewInterface, surface: Surface) {
                userCallback?.onSurfaceCreated(view, surface)
                tryStartPreviewIfReady(assembly)
                scheduleResumePreviewOnSurfaceChange(assembly)
            }

            override fun onSurfaceChanged(view: CameraViewInterface, surface: Surface, width: Int, height: Int) {
                userCallback?.onSurfaceChanged(view, surface, width, height)
                if (isSurfaceResuming(assembly)) {
                    mainHandler.post {
                        beginPreviewSurfaceResume(assembly, generation = assembly.surfaceResumeGeneration)
                    }
                } else {
                    scheduleResumePreviewOnSurfaceChange(assembly)
                }
            }

            override fun onSurfaceDestroy(view: CameraViewInterface, surface: Surface) {
                userCallback?.onSurfaceDestroy(view, surface)
                assembly.mHandler?.stopPreview(false)
            }
        })
    }

    private fun attachPreviewSurfaceListener(assembly: Assembly) {
        val view = assembly.mUVCCameraView as? UVCCameraTextureView ?: return
        if (assembly.wiredPreviewSurfaceView === view) return
        detachPreviewSurfaceListener(assembly)
        val willReleaseListener = UVCCameraTextureView.OnPreviewSurfaceWillReleaseListener {
            if (!activityResumed.get()) return@OnPreviewSurfaceWillReleaseListener
            val handler = assembly.mHandler ?: return@OnPreviewSurfaceWillReleaseListener
            if (handler.isReleased || !handler.isOpened || !handler.isPreviewing) return@OnPreviewSurfaceWillReleaseListener
            if (isSurfaceResuming(assembly)) {
                markSurfaceResumePending(assembly)
                return@OnPreviewSurfaceWillReleaseListener
            }
            if (!tryBeginSurfaceResume(assembly)) {
                markSurfaceResumePending(assembly)
                return@OnPreviewSurfaceWillReleaseListener
            }
            handler.stopPreview(true)
        }
        assembly.previewWillReleaseListener = willReleaseListener
        assembly.wiredPreviewSurfaceView = view
        view.addOnPreviewSurfaceWillReleaseListener(willReleaseListener)
        view.setPreviewSurfaceResizeGate {
            val h = assembly.mHandler
            if (h == null || h.isReleased || !h.isOpened) return@setPreviewSurfaceResizeGate true
            !(isSurfaceResuming(assembly) && h.isPreviewing)
        }
    }

    private fun detachPreviewSurfaceListener(assembly: Assembly?) {
        if (assembly == null) return
        val listener = assembly.previewWillReleaseListener ?: return
        (assembly.wiredPreviewSurfaceView as? UVCCameraTextureView)?.let { view ->
            view.removeOnPreviewSurfaceWillReleaseListener(listener)
            view.setPreviewSurfaceResizeGate(null)
        }
        assembly.previewWillReleaseListener = null
        assembly.wiredPreviewSurfaceView = null
        previewResumeRunnables.remove(assemblyKeyOf(assembly))?.let { mainHandler.removeCallbacks(it) }
    }

    private fun isSurfaceResuming(assembly: Assembly): Boolean =
        surfaceResumingKeys[assemblyKeyOf(assembly)]?.get() == true

    private fun tryBeginSurfaceResume(assembly: Assembly): Boolean {
        val key = assemblyKeyOf(assembly)
        val flag = surfaceResumingKeys.getOrPut(key) { AtomicBoolean(false) }
        return flag.compareAndSet(false, true)
    }

    private fun markSurfaceResumePending(assembly: Assembly) {
        surfaceResumePendingKeys.getOrPut(assemblyKeyOf(assembly)) { AtomicBoolean(false) }.set(true)
    }

    private fun endSurfaceResume(assembly: Assembly, schedulePending: Boolean = true) {
        val key = assemblyKeyOf(assembly)
        surfaceResumingKeys[key]?.set(false)
        if (schedulePending && surfaceResumePendingKeys[key]?.compareAndSet(true, false) == true) {
            scheduleResumePreviewOnSurfaceChange(assembly)
        }
    }

    /**
     * 布局/Surface 变更入口：防抖合并，仅最后一次生效；进行中则标记 pending，完成后补跑。
     */
    private fun scheduleResumePreviewOnSurfaceChange(assembly: Assembly) {
        if (!activityResumed.get()) return
        assembly.surfaceResumeGeneration++
        val generation = assembly.surfaceResumeGeneration
        if (isSurfaceResuming(assembly)) {
            markSurfaceResumePending(assembly)
        }
        val key = assemblyKeyOf(assembly)
        previewResumeRunnables.remove(key)?.let { mainHandler.removeCallbacks(it) }
        val runnable = Runnable {
            if (generation != assembly.surfaceResumeGeneration) return@Runnable
            dispatchPreviewSurfaceResume(assembly, generation)
        }
        previewResumeRunnables[key] = runnable
        mainHandler.postDelayed(runnable, PREVIEW_SURFACE_DEBOUNCE_MS)
    }

    private fun dispatchPreviewSurfaceResume(assembly: Assembly, generation: Int) {
        if (!activityResumed.get()) return
        if (generation != assembly.surfaceResumeGeneration) return
        if (assembly.frameOnly) return
        if (isRestarting(assembly.getCameraKey())) return
        val alreadyResuming = isSurfaceResuming(assembly)
        if (!alreadyResuming && !tryBeginSurfaceResume(assembly)) {
            markSurfaceResumePending(assembly)
            return
        }
        beginPreviewSurfaceResume(assembly, generation = generation)
    }

    /**
     * TextureView 尺寸变化 / onResume 重建预览 Surface 后，将 UVC 预览重新绑定到新 SurfaceTexture。
     * 串行执行 stop → start，避免快速布局变化时 native 层并发 stopPreview 崩溃。
     */
    private fun beginPreviewSurfaceResume(
        assembly: Assembly,
        attempt: Int = 0,
        generation: Int = assembly.surfaceResumeGeneration,
    ) {
        if (!activityResumed.get()) {
            endSurfaceResume(assembly, schedulePending = false)
            return
        }
        if (generation != assembly.surfaceResumeGeneration) {
            endSurfaceResume(assembly, schedulePending = false)
            return
        }
        if (assembly.frameOnly) {
            endSurfaceResume(assembly, schedulePending = false)
            return
        }
        if (isRestarting(assembly.getCameraKey())) {
            endSurfaceResume(assembly, schedulePending = false)
            return
        }
        val handler = assembly.mHandler ?: run {
            endSurfaceResume(assembly)
            return
        }
        if (handler.isReleased || !handler.isOpened) {
            endSurfaceResume(assembly)
            return
        }
        if (handler.isPreviewing) {
            if (attempt == 0) {
                handler.stopPreview(false)
            }
            if (attempt < 80) {
                mainHandler.postDelayed({ beginPreviewSurfaceResume(assembly, attempt + 1, generation) }, 50)
            } else {
                endSurfaceResume(assembly)
            }
            return
        }
        val view = assembly.mUVCCameraView ?: run {
            endSurfaceResume(assembly)
            return
        }
        val previewTexture = view.surfaceTexture
        if (previewTexture == null) {
            if (attempt < 40) {
                mainHandler.postDelayed({ beginPreviewSurfaceResume(assembly, attempt + 1, generation) }, 50)
            } else {
                endSurfaceResume(assembly)
            }
            return
        }
        try {
            handler.startPreview(Surface(previewTexture))
        } catch (t: Throwable) {
            Log.e(TAG, "beginPreviewSurfaceResume: ${t.message}")
        } finally {
            endSurfaceResume(assembly)
        }
    }

    /** 更新已注册摄像头的预览参数（修改分辨率会重建 Handler，短暂断流） */
    @JvmOverloads
    fun setCameraConfig(key: CameraKey, cameraConfig: YUVCCameraConfig, reinit: Boolean = true) {
        val assembly = findAssembly(key) ?: return
        assembly.applyConfig(cameraConfig)
        applyMirror(assembly)
        if (reinit && assembly.mHandler != null) {
            initCamera(assembly)
            val device = findUsbDeviceForAssembly(assembly)
            if (device != null && mUSBMonitor?.hasPermission(device) == true) {
                mUSBMonitor?.requestPermission(device)
            }
        }
    }

    // endregion

    // region 监听 / 生命周期
    //
    // 必须与 Activity 生命周期绑定：
    //   onStart() -> Activity.onStart
    //   onStop()  -> Activity.onStop（会 unregister USB）
    //   onDestroy() -> Activity.onDestroy（释放全部资源）

    fun setListener(vId: Int, pId: Int, yUvcListener: YUVCListener?) {
        findAssembly(CameraKey(vId, pId))?.yuvcListener = yUvcListener
    }

    fun setListener(key: CameraKey, yUvcListener: YUVCListener?) {
        findAssembly(key)?.yuvcListener = yUvcListener
    }

    fun setListener(pId: Int, vId: Int, width: Int, height: Int, bitmapYListener: BitmapListener?) {
        val a = findAssembly(CameraKey(pId, vId)) ?: return
        a.bitmapYListener = bitmapYListener
        // 不再用 w/h 覆盖 assembly.width/height，避免 BitmapListener 传入旧尺寸
        // 导致后续帧用错误宽高生成 Bitmap/触发 nv21ToBitmap 越界。
        // 实际帧尺寸以 Handler 协商结果为准，由 createHandler / applyConfig 设置。
    }

    fun setListener(key: CameraKey, width: Int, height: Int, bitmapYListener: BitmapListener?) {
        val a = findAssembly(key) ?: return
        a.bitmapYListener = bitmapYListener
        // 不再用 w/h 覆盖 assembly.width/height，避免 BitmapListener 传入旧尺寸
        // 导致后续帧用错误宽高生成 Bitmap/触发 nv21ToBitmap 越界。
        // 实际帧尺寸以 Handler 协商结果为准，由 createHandler / applyConfig 设置。
    }

    fun setDeviceListener(listener: YUVCDeviceListener?) {
        config.deviceListener = listener
    }

    fun setErrorListener(listener: YUVCErrorListener?) {
        config.errorListener = listener
    }

    /**
     * Activity 进入前台：注册 USB 监视器，恢复已 pause 的 [UVCCameraTextureView]。
     * 不会主动关闭已打开的摄像头（与旧版「先全量 onStop 再 register」不同，避免权限页卡死）。
     */
    fun onStart() {
        activityResumed.set(true)
        try {
            ensureUsbMonitorRegistered()
            for (item in assemblies) {
                val view = item.mUVCCameraView
                if (view != null && item.isOnPause) {
                    view.onResume()
                    item.isOnPause = false
                }
                tryStartPreviewIfReady(item)
            }
            if (config.autoReconnectOnHotPlug) {
                tryAutoReconnectAll()
            }
            // 沉浸式/复杂布局常在首帧后才完成 relayout，延迟补一次预览绑定
            mainHandler.postDelayed({ retryPreviewAfterLayoutSettle() }, PREVIEW_LAYOUT_SETTLE_MS)
        } catch (t: Throwable) {
            Log.e(TAG, "打开摄像头失败${t.message}")
        }
    }

    /**
     * Handler 已 open 且 Surface 就绪，但预览尚未绑定时补开（取流正常、TextureView 黑屏时有效）。
     */
    private fun tryStartPreviewIfReady(assembly: Assembly) {
        if (!activityResumed.get()) return
        if (assembly.frameOnly) return
        if (isRestarting(assembly.getCameraKey())) return
        if (isSurfaceResuming(assembly)) return
        val handler = assembly.mHandler ?: return
        if (handler.isReleased || !handler.isOpened || handler.isPreviewing) return
        val view = assembly.mUVCCameraView ?: return
        val st = view.surfaceTexture ?: return
        try {
            handler.startPreview(Surface(st))
        } catch (t: Throwable) {
            Log.e(TAG, "tryStartPreviewIfReady: ${t.message}")
        }
    }

    /** 首屏布局稳定后，为仍未预览的路由再试一次 startPreview */
    private fun retryPreviewAfterLayoutSettle() {
        if (!activityResumed.get()) return
        for (item in assemblies) {
            tryStartPreviewIfReady(item)
        }
    }

    /** 取消所有待执行的预览 Surface 恢复，避免 onStop 与布局恢复任务并发 stopPreview */
    private fun cancelAllPreviewSurfaceResume() {
        for (item in assemblies) {
            item.surfaceResumeGeneration++
            val key = assemblyKeyOf(item)
            surfaceResumingKeys[key]?.set(false)
            surfaceResumePendingKeys[key]?.set(false)
        }
        for (runnable in previewResumeRunnables.values) {
            mainHandler.removeCallbacks(runnable)
        }
        previewResumeRunnables.clear()
    }

    fun onStop(usbDevice: UsbDevice) {
        val key = CameraKey(usbDevice.vendorId, usbDevice.productId)
        onStop(key)
    }

    fun onStop(vId: Int, pId: Int) {
        val key = CameraKey(vId, pId)
        onStop(key)
    }

    fun onStop(key: CameraKey) {
        try {
            stopRecording(key)
            findAssembly(key)?.mHandler?.close()
        } catch (t: Throwable) {
            Log.e(TAG, "停止摄像头失败${t.message}")
        }
    }

    /**
     * Activity 进入后台：停止全部录制、关闭 Handler、暂停 TextureView、[USBMonitor.unregister]。
     * 之后调用 [requestPermission] 前须 [ensureUsbMonitorRegistered] 或再次 [onStart]。
     */
    fun onStop() {
        activityResumed.set(false)
        cancelAllPreviewSurfaceResume()
        try {
            stopAllRecording()
            for (item in assemblies) {
                val view = item.mUVCCameraView
                if (view != null && !item.isOnPause) {
                    view.onPause()
                    item.isOnPause = true
                }
                item.mHandler?.close()
            }
            mUSBMonitor?.unregister()
        } catch (t: Throwable) {
            Log.e(TAG, "停止摄像头失败${t.message}")
        }
    }

    /** 页面销毁：释放监视器、协程、全部 [Assembly]，实例不可再用 */
    fun onDestroy() {
        activityResumed.set(false)
        try {
            stopAllRecording()
            stopAllFrameWorkers()
            frameScope.cancel()
            for (item in assemblies) {
                releaseOffscreen(item)
                item.mHandler?.close()
                item.mHandler?.release()
                item.mHandler = null
                item.mUVCCameraView = null
            }
            assemblies.clear()
            mUSBMonitor?.destroy()
            mUSBMonitor = null
        } catch (t: Throwable) {
            Log.e(TAG, "注销摄像头失败${t.message}")
        }
    }

    // endregion

    // region 状态查询（须在摄像头已 add 且尽量在 onStart 之后调用）

    /** Handler 是否已 open（USB 已授权并连接） */
    fun isOpened(vId: Int, pId: Int): Boolean = isOpened(CameraKey(vId, pId))

    fun isOpened(key: CameraKey): Boolean = findAssembly(key)?.mHandler?.isOpened == true

    fun isPreviewing(vId: Int, pId: Int): Boolean = isPreviewing(CameraKey(vId, pId))

    fun isPreviewing(key: CameraKey): Boolean = findAssembly(key)?.mHandler?.isPreviewing == true

    fun isRunSuccess(vId: Int, pId: Int): Boolean = findAssembly(CameraKey(vId, pId))?.runSuccess == true

    fun isRunSuccess(key: CameraKey): Boolean = findAssembly(key)?.runSuccess == true

    fun getPreviewSize(vId: Int, pId: Int): IntArray? = getPreviewSize(CameraKey(vId, pId))

    fun getPreviewSize(key: CameraKey): IntArray? {
        val h = findAssembly(key)?.mHandler ?: return null
        return intArrayOf(h.width, h.height)
    }

    fun getAssemblyState(vId: Int, pId: Int): YUVCAssemblyState? = getAssemblyState(CameraKey(vId, pId))

    fun getAssemblyState(key: CameraKey): YUVCAssemblyState? {
        val a = findAssembly(key) ?: return null
        val h = a.mHandler
        return YUVCAssemblyState(
            key,
            a.runSuccess,
            h?.isOpened == true,
            h?.isPreviewing == true,
            h?.isRecording == true,
            h?.width ?: a.width,
            h?.height ?: a.height,
            getPreviewFps(key),
        )
    }

    /** 预览渲染帧率（无 TextureView 时为 0） */
    fun getPreviewFps(vId: Int, pId: Int): Float = getPreviewFps(CameraKey(vId, pId))

    fun getPreviewFps(key: CameraKey): Float {
        val view = findAssembly(key)?.mUVCCameraView as? UVCCameraTextureView ?: return 0f
        return view.fps
    }

    fun getSupportedSizeJson(vId: Int, pId: Int): String? = getSupportedSizeJson(CameraKey(vId, pId))

    fun getSupportedSizeJson(key: CameraKey): String? = findAssembly(key)?.mHandler?.supportedSize

    fun getSupportedSizeList(vId: Int, pId: Int): List<Size>? = getSupportedSizeList(CameraKey(vId, pId))

    @Suppress("RETURN_TYPE_MISMATCH_ON_OVERRIDE")
    fun getSupportedSizeList(key: CameraKey): List<Size>? =
        findAssembly(key)?.mHandler?.supportedSizeList?.toList()

    // endregion

    // region 拍照
    //
    // 有 TextureView：走底层 captureStill 保存 PNG
    // frameOnly / 无视图：用 [AssemblyFrameWorker.lastNv21] 转 Bitmap 再压缩

    companion object {
        /** 为 true 时输出 USB 连接相关 Verbose 日志 */
        @JvmField
        var showLog: Boolean = false

        private const val TAG = "YUVC"
        private const val RESTART_GUARD_MS = 3000L
        private const val RESTART_CONNECT_INITIAL_DELAY_MS = 150L
        private const val RESTART_CONNECT_POLL_MS = 50L
        private const val RESTART_CONNECT_MAX_ATTEMPTS = 30

        /** close 后 mUVCCamera 会先置 null，但 libusb release 可能仍在进行 */
        private const val RESTART_USB_SETTLE_MS = 500L
        private const val PREVIEW_SURFACE_DEBOUNCE_MS = 300L

        /** 沉浸式/工具栏布局稳定后再补绑预览 */
        private const val PREVIEW_LAYOUT_SETTLE_MS = 600L

        /** 分段切段后等待编码器/EGL 完全释放再开下一段 */
        private const val RECORDING_SEGMENT_SETTLE_MS = 1500L
        private val VIDEO_NAME_FORMAT = SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.US)
        private val PHOTO_NAME_FORMAT = VIDEO_NAME_FORMAT

        @JvmStatic
        fun defaultVideoFileName(): String = "video_${VIDEO_NAME_FORMAT.format(Date())}.mp4"

        @JvmStatic
        fun defaultPhotoFileName(): String = "photo_${PHOTO_NAME_FORMAT.format(Date())}.png"

        @JvmStatic
        fun normalizePhotoFileName(fileName: String?): String {
            val raw = fileName?.trim().orEmpty()
            val name = if (raw.isEmpty()) defaultPhotoFileName()
            else if (raw.endsWith(".png", true) || raw.endsWith(".jpg", true)) raw
            else "$raw.png"
            return name.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        }

        @JvmStatic
        fun normalizeVideoFileName(fileName: String?): String {
            val raw = fileName?.trim().orEmpty()
            val name = if (raw.isEmpty()) defaultVideoFileName()
            else if (raw.endsWith(".mp4", true)) raw else "$raw.mp4"
            return name.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        }

        /** 分段录制基名（去掉 .mp4 后缀并清理非法字符） */
        @JvmStatic
        fun normalizeRecordBaseName(fileName: String?): String {
            val raw = fileName?.trim().orEmpty()
            val base = if (raw.isEmpty()) {
                stripMp4Extension(defaultVideoFileName())
            } else {
                stripMp4Extension(raw)
            }
            return base.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        }

        private fun stripMp4Extension(name: String): String =
            if (name.endsWith(".mp4", ignoreCase = true)) name.dropLast(4) else name

        /** 生成分段文件名，如 哈哈哈_01.mp4 */
        @JvmStatic
        fun buildSegmentedRecordFile(directory: File?, baseName: String?, segmentIndex: Int): File? {
            if (directory == null) return null
            val base = normalizeRecordBaseName(baseName)
            val name = String.format(Locale.US, "%s_%02d", base, segmentIndex.coerceAtLeast(1))
            return buildRecordFile(directory, name)
        }

        @JvmStatic
        fun getRecordDirectoryOptions(context: Context): MutableList<RecordDirOption> {
            val list = mutableListOf<RecordDirOption>()
            val seen = mutableSetOf<String>()
            val pairs = arrayOf(
                "Download" to Environment.DIRECTORY_DOWNLOADS,
                "Pictures" to Environment.DIRECTORY_PICTURES,
                "Movies" to Environment.DIRECTORY_MOVIES,
                "DCIM" to Environment.DIRECTORY_DCIM,
                "Documents" to Environment.DIRECTORY_DOCUMENTS,
            )
            for ((label, type) in pairs) {
                addRecordDir(list, seen, label, Environment.getExternalStoragePublicDirectory(type))
            }
            addRecordDir(list, seen, "Download", context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS))
            addRecordDir(list, seen, "Movies", context.getExternalFilesDir(Environment.DIRECTORY_MOVIES))
            if (list.isEmpty()) addRecordDir(list, seen, "App", context.filesDir)
            return list
        }

        private fun addRecordDir(
            list: MutableList<RecordDirOption>,
            seen: MutableSet<String>,
            label: String,
            dir: File?,
        ) {
            if (dir == null) return
            val key = dir.absolutePath
            if (!seen.add(key)) return
            try {
                dir.mkdirs()
                if (dir.exists() && dir.canWrite()) list.add(RecordDirOption(label, dir))
            } catch (_: Throwable) {
            }
        }

        @JvmStatic
        fun buildRecordFile(directory: File?, fileName: String?): File? {
            if (directory == null) return null
            directory.mkdirs()
            if (!directory.canWrite()) return null
            return File(directory, normalizeVideoFileName(fileName))
        }

        @JvmStatic
        fun buildPhotoFile(directory: File?, fileName: String?): File? {
            if (directory == null) return null
            directory.mkdirs()
            if (!directory.canWrite()) return null
            return File(directory, normalizePhotoFileName(fileName))
        }

        @JvmStatic
        fun formatRecordDuration(seconds: Long): String {
            val h = seconds / 3600
            val m = (seconds % 3600) / 60
            val s = seconds % 60
            return if (h > 0) String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
            else String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    /** 使用预览视图截屏保存 PNG（需已连接并预览） */
    @JvmOverloads
    fun captureStill(vId: Int, pId: Int, outputPath: String? = null, listener: YUVCPhotoListener? = null) {
        captureStill(CameraKey(vId, pId), outputPath, listener)
    }

    @JvmOverloads
    fun captureStill(key: CameraKey, outputPath: String? = null, listener: YUVCPhotoListener? = null) {
        val assembly = findAssembly(key) ?: run {
            notifyPhotoError(key, listener, IllegalStateException("未注册摄像头: $key"))
            return
        }
        val path = outputPath?.takeIf { it.isNotBlank() }
            ?: buildPhotoFile(
                requireContext().getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                null,
            )?.absolutePath
        if (path == null) {
            notifyPhotoError(key, listener, IllegalStateException("无法生成保存路径"))
            return
        }
        if (assembly.frameOnly || assembly.mUVCCameraView == null) {
            captureStillFromLastFrame(assembly, path, listener)
            return
        }
        val handler = assembly.mHandler
        if (handler == null || !handler.isOpened) {
            notifyPhotoError(key, listener, IllegalStateException("摄像头未就绪"))
            return
        }
        pendingPhotoJobs[assemblyKeyOf(assembly)]?.cancel()
        handler.captureStill(path)
        pendingPhotoJobs[assemblyKeyOf(assembly)] = frameScope.launch {
            repeat(30) {
                delay(100.milliseconds)
                val f = File(path)
                if (f.exists() && f.length() > 0) {
                    if (config.notifyMediaScanner) scanMedia(path)
                    runOnUi { listener?.onCaptureSuccess(path) }
                    pendingPhotoJobs.remove(assemblyKeyOf(assembly))
                    return@launch
                }
            }
            notifyPhotoError(key, listener, IllegalStateException("拍照超时: $path"))
            pendingPhotoJobs.remove(assemblyKeyOf(assembly))
        }
    }

    private fun captureStillFromLastFrame(assembly: Assembly, path: String, listener: YUVCPhotoListener?) {
        val key = assembly.getCameraKey()
        frameScope.launch {
            try {
                val worker = frameWorkers[assemblyKeyOf(assembly)]
                val data = worker?.lastNv21
                if (data == null) {
                    notifyPhotoError(key, listener, IllegalStateException("尚无可用帧"))
                    return@launch
                }
                // 用 lastNv21 自带的尺寸，避免 setCameraConfig 改写 assembly.width/height 后
                // 旧帧被新尺寸 Bitmap 解码而越界
                val w = worker.lastNv21Width
                val h = worker.lastNv21Height
                if (w <= 0 || h <= 0 || data.size != w * h * 3 / 2) {
                    notifyPhotoError(key, listener, IllegalStateException("最后一帧尺寸无效: ${w}x$h, size=${data.size}"))
                    return@launch
                }
                val bitmap = if (config.useRenderScriptForBitmap) {
                    nv21ToBitmap(data, w, h, requireContext())
                } else {
                    nv21ToBitmap(data, w, h)
                }
                BufferedOutputStream(FileOutputStream(path)).use { os ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, os)
                }
                if (config.notifyMediaScanner) scanMedia(path)
                runOnUi { listener?.onCaptureSuccess(path) }
            } catch (e: Exception) {
                notifyPhotoError(key, listener, e)
            }
        }
    }

    private fun notifyPhotoError(key: CameraKey, listener: YUVCPhotoListener?, e: Exception) {
        config.errorListener?.onError(key, e)
        runOnUi { listener?.onCaptureError(e) }
    }

    // endregion

    // region 图像调节（依赖 UVCCamera PU_*，仅部分设备支持；须已 open）

    fun isControlSupported(vId: Int, pId: Int, flag: Int): Boolean =
        isControlSupported(CameraKey(vId, pId), flag)

    fun isControlSupported(key: CameraKey, flag: Int): Boolean =
        findAssembly(key)?.mHandler?.checkSupportFlag(flag.toLong()) == true

    fun getBrightness(vId: Int, pId: Int): Int = getBrightness(CameraKey(vId, pId))

    fun getBrightness(key: CameraKey): Int =
        findAssembly(key)?.mHandler?.getValue(UVCCamera.PU_BRIGHTNESS) ?: 0

    fun setBrightness(vId: Int, pId: Int, value: Int): Int = setBrightness(CameraKey(vId, pId), value)

    fun setBrightness(key: CameraKey, value: Int): Int =
        findAssembly(key)?.mHandler?.setValue(UVCCamera.PU_BRIGHTNESS, value) ?: value

    fun getContrast(vId: Int, pId: Int): Int = getContrast(CameraKey(vId, pId))

    fun getContrast(key: CameraKey): Int =
        findAssembly(key)?.mHandler?.getValue(UVCCamera.PU_CONTRAST) ?: 0

    fun setContrast(vId: Int, pId: Int, value: Int): Int = setContrast(CameraKey(vId, pId), value)

    fun setContrast(key: CameraKey, value: Int): Int =
        findAssembly(key)?.mHandler?.setValue(UVCCamera.PU_CONTRAST, value) ?: value

    fun resetBrightness(vId: Int, pId: Int): Int = resetBrightness(CameraKey(vId, pId))

    fun resetBrightness(key: CameraKey): Int =
        findAssembly(key)?.mHandler?.resetValue(UVCCamera.PU_BRIGHTNESS) ?: 0

    fun resetContrast(vId: Int, pId: Int): Int = resetContrast(CameraKey(vId, pId))

    fun resetContrast(key: CameraKey): Int =
        findAssembly(key)?.mHandler?.resetValue(UVCCamera.PU_CONTRAST) ?: 0

    /**
     * 预览镜像：0 正常，1 水平，2 垂直，3 双向（修改 TextureView scale）。
     */
    fun setMirror(vId: Int, pId: Int, mirrorMode: Int) {
        val a = findAssembly(CameraKey(vId, pId)) ?: return
        a.mirrorMode = mirrorMode
        applyMirror(a)
    }

    fun setMirror(key: CameraKey, mirrorMode: Int) {
        val a = findAssembly(key) ?: return
        a.mirrorMode = mirrorMode
        applyMirror(a)
    }

    private fun applyMirror(assembly: Assembly) {
        val view = assembly.mUVCCameraView as? UVCCameraTextureView ?: return
        when (assembly.mirrorMode) {
            IRendererCommon.MIRROR_HORIZONTAL -> {
                view.scaleX = -1f
                view.scaleY = 1f
            }

            IRendererCommon.MIRROR_VERTICAL -> {
                view.scaleX = 1f
                view.scaleY = -1f
            }

            IRendererCommon.MIRROR_BOTH -> {
                view.scaleX = -1f
                view.scaleY = -1f
            }

            else -> {
                view.scaleX = 1f
                view.scaleY = 1f
            }
        }
    }

    // endregion

    // region 录制
    //
    // startRecording 若尚未 open 会返回 false 并内部排队，连接成功后自动开始
    // 使用 YUVC.buildRecordFile / getRecordDirectoryOptions 生成路径

    fun isRecording(vId: Int, pId: Int): Boolean = isRecording(CameraKey(vId, pId))

    fun isRecording(key: CameraKey): Boolean = findAssembly(key)?.mHandler?.isRecording == true

    fun hasPendingRecording(vId: Int, pId: Int): Boolean = hasPendingRecording(CameraKey(vId, pId))

    fun hasPendingRecording(key: CameraKey): Boolean = pendingRecords.containsKey(keyStr(key))

    @JvmOverloads
    fun startRecording(vId: Int, pId: Int, outputPath: String, listener: YUVCRecordListener? = null): Boolean =
        startRecording(CameraKey(vId, pId), outputPath, listener)

    @JvmOverloads
    fun startRecording(key: CameraKey, outputPath: String, listener: YUVCRecordListener? = null): Boolean {
        val assembly = findAssembly(key) ?: return false
        val handler = assembly.mHandler ?: return false
        val k = keyStr(key)
        if (handler.isRecording) return true
        if (!handler.isOpened) {
            pendingRecords[k] = PendingRecord(outputPath, listener)
            watchPendingRecording(key)
            return false
        }
        startRecordingNow(key, outputPath, listener)
        return true
    }

    fun stopRecording(vId: Int, pId: Int) = stopRecording(CameraKey(vId, pId))

    fun stopRecording(key: CameraKey) {
        cancelPendingRecording(key)
        findAssembly(key)?.mHandler?.stopRecording()
    }

    /** 标记进入分段录制，段间 stop 时保留录制回调 */
    fun beginSegmentRecording(key: CameraKey) {
        segmentRecordingKeys.add(keyStr(key))
    }

    /** 结束分段录制，恢复单次录制的回调清理逻辑 */
    fun endSegmentRecording(key: CameraKey) {
        val k = keyStr(key)
        segmentRecordingKeys.remove(k)
        clearRecordCallback(key)
    }

    /**
     * 分段录制：等待上一段编码器完全释放且预览恢复后再写入新文件。
     * 避免快速 stop→start 时 isRecording 仍为 true 或预览被 stopCapture 破坏。
     */
    @JvmOverloads
    fun startRecordingSegment(
        vId: Int,
        pId: Int,
        outputPath: String,
        listener: YUVCRecordListener? = null,
    ) = startRecordingSegment(CameraKey(vId, pId), outputPath, listener)

    @JvmOverloads
    fun startRecordingSegment(
        key: CameraKey,
        outputPath: String,
        listener: YUVCRecordListener? = null,
        attempt: Int = 0,
        awaitSettle: Boolean = true,
    ) {
        val assembly = findAssembly(key)
        val handler = assembly?.mHandler
        if (handler == null || handler.isReleased) {
            retrySegmentStart(key, outputPath, listener, attempt, 60, "摄像头未就绪，无法开始下一段")
            return
        }
        if (!handler.isOpened) {
            val k = keyStr(key)
            pendingRecords[k] = PendingRecord(outputPath, listener)
            watchPendingRecording(key)
            return
        }
        if (handler.isRecording) {
            retrySegmentStart(key, outputPath, listener, attempt, 100, "等待上一段结束超时")
            return
        }
        if (!handler.isPreviewing) {
            preparePreviewBetweenSegments(assembly)
            retrySegmentStart(key, outputPath, listener, attempt, 120, "预览恢复失败，无法开始下一段")
            return
        }
        preparePreviewBetweenSegments(assembly)
        if (awaitSettle) {
            mainHandler.postDelayed({
                startRecordingSegment(key, outputPath, listener, attempt, awaitSettle = false)
            }, RECORDING_SEGMENT_SETTLE_MS)
            return
        }
        startRecordingNow(key, outputPath, listener)
    }

    /** 段间释放编码器并刷新预览，防止 TextureView 渲染管线卡死 */
    private fun preparePreviewBetweenSegments(assembly: Assembly) {
        val view = assembly.mUVCCameraView as? UVCCameraTextureView ?: return
        runOnUi {
            view.setVideoEncoder(null)
            view.requestPreviewRender()
        }
        tryStartPreviewIfReady(assembly)
    }

    private fun retrySegmentStart(
        key: CameraKey,
        outputPath: String,
        listener: YUVCRecordListener?,
        attempt: Int,
        maxAttempts: Int,
        timeoutMessage: String,
    ) {
        if (attempt < maxAttempts) {
            mainHandler.postDelayed({ startRecordingSegment(key, outputPath, listener, attempt + 1) }, 100)
        } else {
            failSegmentStart(key, listener, attempt, maxAttempts, timeoutMessage)
        }
    }

    private fun failSegmentStart(
        key: CameraKey,
        listener: YUVCRecordListener?,
        attempt: Int,
        maxAttempts: Int,
        message: String,
    ) {
        if (attempt >= maxAttempts) {
            val err = IllegalStateException(message)
            config.errorListener?.onError(key, err)
            runOnUi { listener?.onError(err) }
        }
    }

    // endregion

    // region USB / 权限 / 重连

    /** 当前枚举到的 UVC 设备列表（可能含 null，使用前请判空） */
    val usbDevice: MutableList<UsbDevice?>
        get() = if (mUSBMonitor != null) getUsbDevice(mUSBMonitor!!) else mutableListOf()

    fun getUsbDevice(mUSBMonitor: USBMonitor): MutableList<UsbDevice?> {
        val filter = DeviceFilter(-1, -1, 239, 2, -1, null, null, null, false)
        return mUSBMonitor.getDeviceList(filter)
    }

    fun hasPermission(device: UsbDevice): Boolean {
        ensureUsbMonitorRegistered()
        return mUSBMonitor?.hasPermission(device) == true
    }

    /**
     * 申请 USB 权限。会先确保 [USBMonitor] 已 [USBMonitor.register]（未注册时请求会失败或卡住）。
     */
    fun requestPermission(device: UsbDevice): Boolean {
        val monitor = mUSBMonitor ?: return false
        ensureUsbMonitorRegistered()
        return try {
            monitor.requestPermission(device)
        } catch (t: Throwable) {
            Log.e(TAG, "requestPermission 失败", t)
            false
        }
    }

    /** 保证 USB 监视器已注册（onStop 会 unregister） */
    fun ensureUsbMonitorRegistered() {
        val monitor = mUSBMonitor ?: return
        if (!monitor.isRegistered) {
            monitor.register()
        }
    }

    fun findUsbDevice(key: CameraKey): UsbDevice? {
        for (d in usbDevice) if (d != null && key.matches(d)) return d
        return null
    }

    /** 优先按 [Assembly.boundDeviceName] 查找，用于单路重启 / 热插拔恢复。 */
    fun findUsbDeviceForAssembly(assembly: Assembly): UsbDevice? {
        val boundName = assembly.boundDeviceName
        if (!boundName.isNullOrEmpty()) {
            for (d in usbDevice) {
                if (d != null && d.deviceName == boundName && vidPidMatches(assembly, d)) return d
            }
        }
        if (assembly.boundDeviceId >= 0) {
            for (d in usbDevice) {
                if (d != null && d.deviceId == assembly.boundDeviceId && vidPidMatches(assembly, d)) return d
            }
        }
        return findUsbDevice(assembly.getCameraKey())
    }

    /**
     * 检查未成功启动的路由并 [reStart]。[maxAttempts]、[intervalMs] 未传时使用 [YUVCConfig] 中的值。
     */
    @JvmOverloads
    fun autoRestart(millisecond: Int = config.autoRestartIntervalMs, maxAttempts: Int = config.autoRestartMaxAttempts) {
        frameScope.launch {
            repeat(maxAttempts.coerceAtLeast(1)) { attempt ->
                delay(millisecond.toLong().milliseconds)
                if (config.autoRestartOnlyWhenResumed && !activityResumed.get()) return@launch
                for (item in assemblies) {
                    if (!item.runSuccess) {
                        config.errorListener?.onAutoRestart(item.getCameraKey(), attempt + 1)
                        reStart(item.getCameraKey())
                        delay(millisecond.toLong().milliseconds)
                    }
                }
            }
        }
    }

    fun reStart(vId: Int, pId: Int) = reStart(CameraKey(vId, pId))

    fun reStart(device: UsbDevice) {
        reStart(CameraKey(device.vendorId, device.productId))
    }

    fun reStartAll() {
        usbDevice.forEach {
            it?.let {
                reStart(it.vendorId, it.productId)
            }
        }
    }

    fun isRestarting(vId: Int, pId: Int): Boolean = isRestarting(CameraKey(vId, pId))

    fun isRestarting(key: CameraKey): Boolean =
        restartingKeys[keyStr(key)]?.get() == true

    fun isRestarting(usbDevice: UsbDevice): Boolean =
        restartingKeys[keyStr(CameraKey(usbDevice.vendorId, usbDevice.productId))]?.get() == true

    private fun tryBeginRestart(key: CameraKey): Boolean {
        val flag = restartingKeys.getOrPut(keyStr(key)) { AtomicBoolean(false) }
        return flag.compareAndSet(false, true)
    }

    private fun endRestart(key: CameraKey) {
        restartingKeys[keyStr(key)]?.set(false)
    }

    private fun endRestart(usbDevice: UsbDevice) {
        restartingKeys[keyStr(CameraKey(usbDevice.vendorId, usbDevice.productId))]?.set(false)
    }

    private fun scheduleRestartUnlock(key: CameraKey) {
        mainHandler.postDelayed({ endRestart(key) }, RESTART_GUARD_MS)
    }

    /** 等 CameraThread 异步 close 完成后再申请权限，避免 USB 接口仍被占用时重复 open。 */
    private fun scheduleRestartConnect(key: CameraKey, item: Assembly, attempt: Int = 0) {
        mainHandler.postDelayed({
            if (!isRestarting(key)) return@postDelayed
            val handler = item.mHandler
            if (handler != null && !handler.isReleased && handler.isOpened) {
                if (attempt < RESTART_CONNECT_MAX_ATTEMPTS) {
                    scheduleRestartConnect(key, item, attempt + 1)
                } else {
                    Log.w(TAG, "reStart: 等待 close 超时 key=$key")
                    scheduleRestartUsbSettle(key, item)
                }
                return@postDelayed
            }
            scheduleRestartUsbSettle(key, item)
        }, if (attempt == 0) RESTART_CONNECT_INITIAL_DELAY_MS else RESTART_CONNECT_POLL_MS)
    }

    private fun scheduleRestartUsbSettle(key: CameraKey, item: Assembly) {
        mainHandler.postDelayed({
            if (!isRestarting(key)) return@postDelayed
            proceedRestartConnect(key, item)
        }, RESTART_USB_SETTLE_MS)
    }

    private fun proceedRestartConnect(key: CameraKey, item: Assembly) {
        if (!isRestarting(key)) return
        val device = findUsbDeviceForAssembly(item) ?: findUsbDevice(key)
        if (device != null) {
            if (requestPermission(device)) {
                endRestart(key)
            }
        } else {
            endRestart(key)
        }
    }

    /** 预览真正启动后再解除重启锁（避免旧 Handler 残留帧过早解锁）。 */
    private fun waitRestartPreviewReady(key: CameraKey, attempt: Int = 0) {
        if (!isRestarting(key)) return
        val handler = findAssembly(key)?.mHandler
        if (handler != null && handler.isPreviewing) {
            endRestart(key)
            return
        }
        if (attempt >= 60) return
        mainHandler.postDelayed({ waitRestartPreviewReady(key, attempt + 1) }, RESTART_CONNECT_POLL_MS)
    }

    /** 仅重启指定路由，不 unregister 整个 [USBMonitor]，不影响同实例内其他路。 */
    fun reStart(key: CameraKey) {
        val item = findAssembly(key) ?: return
        if (!tryBeginRestart(key)) {
            if (showLog) Log.v(TAG, "reStart ignored, already restarting: $key")
            return
        }
        scheduleRestartUnlock(key)
        item.runSuccess = false
        item.awaitingReconnect = true
        try {
            stopRecording(key)
            stopFrameWorker(item)
            val handler = item.mHandler
            if (handler != null && !handler.isReleased) {
                handler.close()
            }
            val view = item.mUVCCameraView
            if (view != null && item.isOnPause) {
                view.onResume()
                item.isOnPause = false
            }
            // 不在此处 initCamera：仅 close，由 onConnect 统一 initCamera + open，避免重复创建 Handler
            scheduleRestartConnect(key, item)
        } catch (t: Throwable) {
            endRestart(key)
            Log.e(TAG, "重启摄像头失败${t.message}")
            config.errorListener?.onError(key, t as? Exception ?: Exception(t))
        }
    }

    /**
     * 在超时时间内等待 [Assembly.runSuccess]，供启动检测使用。
     */
    suspend fun awaitReady(key: CameraKey, timeoutMs: Long = 10_000, pollMs: Long = 200): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (findAssembly(key)?.runSuccess == true) return true
            delay(pollMs.milliseconds)
        }
        return findAssembly(key)?.runSuccess == true
    }

    fun remove(vId: Int, pId: Int) = remove(CameraKey(vId, pId))

    fun remove(key: CameraKey) {
        endRestart(key)
        val assembly = findAssembly(key)
        detachPreviewSurfaceListener(assembly)
        stopRecording(key)
        clearRecordCallback(key)
        stopFrameWorker(assembly)
        releaseOffscreen(assembly)
        assembly?.mHandler?.close()
        assembly?.mHandler?.release()
        assembly?.mHandler = null
        assembly?.boundDeviceName = null
        assembly?.boundDeviceId = -1
        assembly?.awaitingReconnect = false
        assemblies.remove(assembly)
    }

    fun removeAll() {
        stopAllRecording()
        stopAllFrameWorkers()
        offscreenTextures.values.forEach { it.release() }
        offscreenTextures.clear()
        for (item in assemblies) {
            item.mHandler?.close()
            item.mHandler?.release()
            item.mHandler = null
        }
        assemblies.clear()
    }

    // endregion

    // region 内部实现
    //
    // initCamera：重建 UVCCameraHandler，注册 IFrameCallback，启动 AssemblyFrameWorker
    // startPreviewForAssembly：必须在主线程；frameOnly 使用离屏 Surface

    /**
     * 创建或重建 [UVCCameraHandler]。
     * - 设置预览宽高比、镜像
     * - 帧回调内仅拷贝 NV21 并 [offer] 到队列，避免阻塞 USB 线程
     */
    private fun initCamera(assembly: Assembly) {
        assembly.mHandler?.close()
        assembly.mHandler?.release()
        assembly.mHandler = null

        assembly.mUVCCameraView?.let { view ->
            view.aspectRatio = (assembly.width / assembly.height.toFloat()).toDouble()
            applyMirror(assembly)
        }

        val parent = resolveActivity()
        assembly.mHandler = UVCCameraHandler.createHandler(
            parent,
            assembly.mUVCCameraView,
            assembly.encoderType,
            assembly.width,
            assembly.height,
            assembly.previewFormat,
            assembly.bandwidthFactor,
        ) { frame: ByteBuffer? ->
            if (frame == null) return@createHandler
            val remaining = frame.remaining()
            if (remaining <= 0) return@createHandler
            val arr = ByteArray(remaining)
            val pos = frame.position()
            frame.get(arr)
            frame.position(pos)
            // 在帧出生时锁定尺寸：setCameraConfig 之后可能短暂出现旧尺寸帧
            // 与新 assembly.width/height 不一致；若不匹配则丢弃，绝不猜测，
            // 避免 dispatchFrame 阶段再去读 assembly 造成越界
            val w = assembly.width
            val h = assembly.height
            if (w <= 0 || h <= 0 || arr.size != w * h * 3 / 2) {
                return@createHandler
            }
            assembly.runSuccess = true
            if (assembly.yuvcListener != null || assembly.bitmapYListener != null) {
                frameWorkers[assemblyKeyOf(assembly)]?.offer(arr, w, h)
            }
        }
        assembly.mHandler?.setRecordAudioEnabled(recordAudioEnabled)
        startFrameWorker(assembly)
    }

    private fun startPreviewForAssembly(item: Assembly, ctrlBlock: USBMonitor.UsbControlBlock?) {
        var handler = item.mHandler
        if (handler == null || handler.isReleased) {
            initCamera(item)
            handler = item.mHandler ?: return
        }
        if (!handler.isOpened) handler.open(ctrlBlock)
        when {
            item.frameOnly -> {
                val st = ensureOffscreenSurface(item)
                handler.startPreview(Surface(st))
            }

            else -> {
                val view = item.mUVCCameraView ?: return
                val st = view.surfaceTexture
                if (st == null) {
                    schedulePreviewWhenSurfaceReady(item)
                    return
                }
                handler.startPreview(Surface(st))
            }
        }
    }

    /** 热插拔重连时 TextureView 的 Surface 可能尚未就绪，短暂轮询后再 startPreview */
    private fun schedulePreviewWhenSurfaceReady(item: Assembly, attempt: Int = 0) {
        if (attempt >= 60) {
            Log.w(TAG, "startPreview: surfaceTexture 等待超时 key=${item.getCameraKey()}")
            return
        }
        val view = item.mUVCCameraView ?: return
        mainHandler.postDelayed({
            val handler = item.mHandler
            if (handler == null || handler.isReleased || !handler.isOpened) return@postDelayed
            if (handler.isPreviewing) return@postDelayed
            val st = view.surfaceTexture
            if (st == null) {
                schedulePreviewWhenSurfaceReady(item, attempt + 1)
                return@postDelayed
            }
            try {
                handler.startPreview(Surface(st))
            } catch (t: Throwable) {
                Log.e(TAG, "startPreview 重试失败${t.message}")
            }
        }, if (attempt == 0) 0L else 50L)
    }

    private fun ensureOffscreenSurface(assembly: Assembly): SurfaceTexture {
        val k = assemblyKeyOf(assembly)
        return offscreenTextures.getOrPut(k) {
            SurfaceTexture(0).apply { setDefaultBufferSize(assembly.width, assembly.height) }
        }
    }

    private fun releaseOffscreen(assembly: Assembly?) {
        if (assembly == null) return
        val k = assemblyKeyOf(assembly)
        offscreenTextures.remove(k)?.release()
    }

    private fun assemblyKeyOf(assembly: Assembly): String = keyStr(assembly.getCameraKey())

    private fun keyStr(key: CameraKey): String =
        if (key.vendorId < 0) "p${key.productId}" else "v${key.vendorId}_p${key.productId}"

    fun findAssembly(vId: Int, pId: Int): Assembly? = findAssembly(CameraKey(vId, pId))

    fun findAssembly(key: CameraKey): Assembly? {
        for (item in assemblies) {
            if (key.matches(item)) return item
        }
        return null
    }

    private fun findAssembly(assembly: Assembly): Assembly? = findAssembly(assembly.getCameraKey())

    private fun startFrameWorker(assembly: Assembly) {
        val k = assemblyKeyOf(assembly)
        frameWorkers[k]?.stop()
        frameWorkers[k] = AssemblyFrameWorker(assembly).also { it.start() }
    }

    private fun stopFrameWorker(assembly: Assembly?) {
        if (assembly == null) return
        frameWorkers.remove(assemblyKeyOf(assembly))?.stop()
    }

    private fun stopAllFrameWorkers() {
        frameWorkers.values.forEach { it.stop() }
        frameWorkers.clear()
    }

    private fun startRecordingNow(
        key: CameraKey,
        outputPath: String,
        listener: YUVCRecordListener?,
    ) {
        val handler = findAssembly(key)?.mHandler ?: return
        if (handler.isRecording) return
        val k = keyStr(key)
        handler.setRecordAudioEnabled(recordAudioEnabled)
        listener?.let { recordListeners[k] = it }
        val callback = object : AbstractUVCCameraHandler.CameraCallback {
            override fun onOpen() {}
            override fun onClose() {}
            override fun onStartPreview() {}
            override fun onStopPreview() {}
            override fun onStartRecording() {
                runOnUi { recordListeners[k]?.onStartRecording() }
            }

            override fun onStopRecording() {
                runOnUi {
                    if (config.notifyMediaScanner) scanMedia(outputPath)
                    recordListeners[k]?.onStopRecording(outputPath)
                    if (k !in segmentRecordingKeys) {
                        clearRecordCallback(key)
                    }
                }
            }

            override fun onError(e: Exception) {
                runOnUi {
                    config.errorListener?.onError(key, e)
                    recordListeners[k]?.onError(e)
                    segmentRecordingKeys.remove(k)
                    clearRecordCallback(key)
                }
            }
        }
        recordCallbacks[k]?.let { handler.removeCallback(it) }
        recordCallbacks[k] = callback
        handler.addCallback(callback)
        handler.startRecording(outputPath)
    }

    private fun watchPendingRecording(key: CameraKey) {
        val k = keyStr(key)
        pendingRecordJobs[k]?.cancel()
        pendingRecordJobs[k] = frameScope.launch {
            repeat(40) {
                delay(500.milliseconds)
                if (!isActive) return@launch
                if (tryStartPendingRecording(key)) return@launch
            }
            val pending = pendingRecords.remove(k) ?: return@launch
            pendingRecordJobs.remove(k)
            val err = IllegalStateException("摄像头连接超时")
            config.errorListener?.onError(key, err)
            runOnUi { pending.listener?.onError(err) }
        }
    }

    private fun tryStartPendingRecording(key: CameraKey): Boolean {
        val k = keyStr(key)
        val pending = pendingRecords[k] ?: return false
        val handler = findAssembly(key)?.mHandler ?: return false
        if (!handler.isOpened) return false
        pendingRecords.remove(k)
        pendingRecordJobs.remove(k)?.cancel()
        val path = pending.outputPath
        val listener = pending.listener
        runOnUi { startRecordingSegment(key, path, listener) }
        return true
    }

    private fun cancelPendingRecording(key: CameraKey) {
        val k = keyStr(key)
        pendingRecords.remove(k)
        pendingRecordJobs.remove(k)?.cancel()
    }

    private fun clearRecordCallback(key: CameraKey) {
        val k = keyStr(key)
        val assembly = findAssembly(key)
        recordCallbacks.remove(k)?.let { assembly?.mHandler?.removeCallback(it) }
        recordListeners.remove(k)
    }

    private fun stopAllRecording() {
        pendingRecords.keys.toList().forEach { k ->
            pendingRecordJobs.remove(k)?.cancel()
        }
        pendingRecords.clear()
        for (item in assemblies) {
            if (item.mHandler?.isRecording == true) item.mHandler?.stopRecording()
        }
    }

    private fun vidPidMatches(assembly: Assembly, device: UsbDevice): Boolean =
        CameraKey(device.vendorId, device.productId).let { key ->
            if (assembly.vendorId < 0) device.productId == assembly.pId
            else key.vendorId == assembly.vendorId && key.productId == assembly.pId
        }

    /** 兼容旧逻辑：仅按 vid/pid 判断路由是否关注该设备类型 */
    private fun deviceMatches(device: UsbDevice, assembly: Assembly): Boolean = vidPidMatches(assembly, device)

    private fun bindAssemblyToDevice(assembly: Assembly, device: UsbDevice) {
        assembly.boundDeviceId = device.deviceId
        assembly.boundDeviceName = device.deviceName
    }

    private fun clearAssemblyConnection(assembly: Assembly) {
        assembly.runSuccess = false
        assembly.boundDeviceId = -1
        assembly.awaitingReconnect = true
    }

    private fun isDeviceOpenedByOtherAssembly(device: UsbDevice, exclude: Assembly?): Boolean {
        for (item in assemblies) {
            if (item === exclude) continue
            if (item.awaitingReconnect) continue
            if (item.mHandler?.isOpened != true) continue
            if (item.boundDeviceName == device.deviceName) return true
            if (item.boundDeviceId >= 0 && item.boundDeviceId == device.deviceId) return true
        }
        return false
    }

    private fun markAssemblyConnected(assembly: Assembly, device: UsbDevice) {
        assembly.awaitingReconnect = false
        bindAssemblyToDevice(assembly, device)
    }

    /** 拔出 / 断开时：该路由是否曾绑定此物理设备 */
    private fun assemblyWasConnectedToDevice(assembly: Assembly, device: UsbDevice): Boolean {
        if (!vidPidMatches(assembly, device)) return false
        val boundName = assembly.boundDeviceName
        if (!boundName.isNullOrEmpty()) return boundName == device.deviceName
        if (assembly.boundDeviceId >= 0) return assembly.boundDeviceId == device.deviceId
        return assembly.mHandler?.isOpened == true
    }

    /**
     * 为该物理设备挑选一条待连接的路由：
     * 1. [Assembly.awaitingReconnect] 为 true（热插拔恢复，不要求 deviceName 一致）；
     * 2. [Assembly.boundDeviceName] 与当前设备路径一致；
     * 3. 从未绑定的同型号空闲路由。
     */
    private fun findAssemblyForConnect(device: UsbDevice): Assembly? {
        if (!isDeviceOpenedByOtherAssembly(device, null)) {
            for (item in assemblies) {
                if (!item.awaitingReconnect) continue
                if (!vidPidMatches(item, device)) continue
                return item
            }
        }
        for (item in assemblies) {
            if (item.boundDeviceName != device.deviceName) continue
            if (!vidPidMatches(item, device)) continue
            if (item.mHandler?.isOpened == true && !item.awaitingReconnect) continue
            return item
        }
        for (item in assemblies) {
            if (!vidPidMatches(item, device)) continue
            if (item.awaitingReconnect) continue
            if (!item.boundDeviceName.isNullOrEmpty()) continue
            if (item.mHandler?.isOpened == true) continue
            if (isDeviceOpenedByOtherAssembly(device, item)) continue
            return item
        }
        return null
    }

    /** 已 open 但未 preview（首次进入或 Surface 晚于 connect 时） */
    private fun findAssemblyNeedingPreview(device: UsbDevice): Assembly? {
        for (item in assemblies) {
            if (!vidPidMatches(item, device)) continue
            val handler = item.mHandler ?: continue
            if (!handler.isOpened || handler.isPreviewing) continue
            if (item.boundDeviceName != null && item.boundDeviceName != device.deviceName && !item.awaitingReconnect) {
                continue
            }
            return item
        }
        return null
    }

    private fun resolveAssemblyForDeviceConnect(device: UsbDevice): Assembly? =
        findAssemblyForConnect(device) ?: findAssemblyNeedingPreview(device)

    private fun handleAssemblyDisconnect(assembly: Assembly) {
        clearAssemblyConnection(assembly)
        try {
            if (assembly.mHandler?.isRecording == true) {
                assembly.mHandler?.stopRecording()
            }
            assembly.mHandler?.close()
            if (config.clearPreviewOnDisconnect) {
                clearPreviewSurface(assembly)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "断开摄像头失败${t.message}")
        }
    }

    /** 将 TextureView 预览区涂黑（停止送帧后最后一帧仍会残留，需主动清屏） */
    private fun clearPreviewSurface(assembly: Assembly) {
        val view = assembly.mUVCCameraView as? UVCCameraTextureView ?: return
        view.clearPreview()
    }

    private fun isMonitorActive(): Boolean = mUSBMonitor != null && activityResumed.get()

    private fun tryAutoReconnectAll() {
        for (device in usbDevice) {
            if (device != null) tryAutoReconnect(device)
        }
    }

    /** 设备插入或前台恢复时，仅为匹配且未打开的路由申请权限（每设备一次）。 */
    private fun tryAutoReconnect(device: UsbDevice) {
        if (!config.autoReconnectOnHotPlug || !isMonitorActive()) return
        if (resolveAssemblyForDeviceConnect(device) == null) return
        ensureUsbMonitorRegistered()
        requestPermission(device)
    }

    private fun isDetachRelevantToInstance(device: UsbDevice): Boolean {
        for (item in assemblies) {
            if (assemblyWasConnectedToDevice(item, device)) return true
            if (item.boundDeviceName == device.deviceName && vidPidMatches(item, device)) return true
        }
        return false
    }

    private fun requireContext(): Context =
        config.getContext() ?: throw IllegalStateException("YUVCConfig 需要 context 或 activity")

    private fun resolveActivity(): Activity {
        return config.resolveActivity()
            ?: throw IllegalStateException("YUVC 需要 Activity（USB 授权、UVCCameraHandler 创建）")
    }

    private fun runOnUi(block: () -> Unit) {
        val act = config.resolveActivity()
        if (act != null) act.runOnUiThread(block)
        else mainHandler.post(block)
    }

    private fun scanMedia(path: String) {
        MediaScannerConnection.scanFile(requireContext(), arrayOf(path), null, null)
    }

    /**
     * USB 事件（每 [YUVC] 实例独立）：
     * - Attach：为已注册且未连接的路由 [requestPermission]
     * - Connect：仅启动匹配该物理设备的一路 [startPreviewForAssembly]
     * - Disconnect / Detach：仅关闭对应路由，保留 assembly 供热插拔恢复
     */
    private val mOnDeviceConnectListener: USBMonitor.OnDeviceConnectListener =
        object : USBMonitor.OnDeviceConnectListener {
            override fun onAttach(device: UsbDevice) {
                if (showLog) Log.v(TAG, "设备onAttach:$device")
                runOnUi {
                    config.deviceListener?.onAttach(device)
                    tryAutoReconnect(device)
                }
            }

            override fun onConnect(device: UsbDevice, ctrlBlock: USBMonitor.UsbControlBlock?, createNew: Boolean) {
                if (showLog) Log.v(TAG, "设备onConnect:$device")
                runOnUi {
                    config.deviceListener?.onConnect(device)
                    val item = resolveAssemblyForDeviceConnect(device) ?: return@runOnUi
                    try {
                        val needReinit = item.awaitingReconnect || item.mHandler?.isOpened != true
                        if (needReinit) {
                            initCamera(item)
                        }
                        markAssemblyConnected(item, device)
                        startPreviewForAssembly(item, ctrlBlock)
                        mainHandler.postDelayed({ tryStartPreviewIfReady(item) }, PREVIEW_LAYOUT_SETTLE_MS)
                        tryStartPendingRecording(item.getCameraKey())
                        if (isRestarting(item.getCameraKey())) {
                            waitRestartPreviewReady(item.getCameraKey())
                        }
                    } catch (t: Throwable) {
                        endRestart(item.getCameraKey())
                        Log.e(TAG, "打开摄像头失败${t.message}")
                        config.errorListener?.onOpenFailed(
                            item.getCameraKey(),
                            t as? Exception ?: Exception(t),
                        )
                    }
                }
            }

            override fun onDisconnect(device: UsbDevice, ctrlBlock: USBMonitor.UsbControlBlock?) {
                if (showLog) Log.v(TAG, "设备onDisconnect:$device")
                runOnUi {
                    var affected = false
                    for (item in assemblies) {
                        if (!assemblyWasConnectedToDevice(item, device)) continue
                        handleAssemblyDisconnect(item)
                        affected = true
                    }
                    if (affected) config.deviceListener?.onDisconnect(device)
                }
            }

            override fun onDettach(device: UsbDevice?) {
                if (showLog) Log.v(TAG, "摄像头已断开:$device")
                if (device == null) return
                runOnUi {
                    config.deviceListener?.onDetach(device)
                    if (config.showDetachToast && isDetachRelevantToInstance(device)) {
                        val ctx = config.getContext()
                        if (ctx != null) {
                            Toast.makeText(ctx, "摄像头已断开", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }

            override fun onCancel(device: UsbDevice?) {
                if (showLog) Log.v(TAG, "设备onCancel:$device")
                if (device != null) {
                    runOnUi {
                        config.deviceListener?.onCancel(device)
                        for (item in assemblies) {
                            if (vidPidMatches(item, device) && isRestarting(item.getCameraKey())) {
                                endRestart(item.getCameraKey())
                            }
                        }
                    }
                }
            }
        }
    // endregion
}
