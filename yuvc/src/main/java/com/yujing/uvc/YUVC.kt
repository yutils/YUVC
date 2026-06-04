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
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/**
 * UVC 多路摄像头封装。默认用法与历史版本一致：`YUVC(activity)` + `add(productId, textureView)`。
 *
 * 进阶能力通过 [YUVCConfig]、[YUVCCameraConfig]、[CameraKey] 配置，见各类 `add` / `setConfig` 重载。
 *
 * @author yujing 3373217@qq.com 2026年06月02日
 */
class YUVC {

    /** 全局行为配置，可在构造后修改部分字段 */
    @JvmField
    val config: YUVCConfig

    private val mainHandler = Handler(Looper.getMainLooper())
    private var mUSBMonitor: USBMonitor?
    val assemblies: MutableList<Assembly> = CopyOnWriteArrayList()
    private val frameScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val frameWorkers = mutableMapOf<String, AssemblyFrameWorker>()
    private val offscreenTextures = mutableMapOf<String, SurfaceTexture>()
    private val recordListeners = mutableMapOf<String, YUVCRecordListener>()
    private val recordCallbacks = mutableMapOf<String, AbstractUVCCameraHandler.CameraCallback>()
    private val pendingRecords = mutableMapOf<String, PendingRecord>()
    private val pendingRecordJobs = mutableMapOf<String, Job>()
    private val pendingPhotoJobs = mutableMapOf<String, Job>()
    private val activityResumed = AtomicBoolean(true)

    /** 是否录制音轨，默认 false */
    var recordAudioEnabled: Boolean = false
        set(value) {
            field = value
            assemblies.forEach { it.mHandler?.setRecordAudioEnabled(value) }
        }

    /** 兼容旧版：等价于 `YUVC(YUVCConfig(activity))` */
    @JvmOverloads
    constructor(activity: AppCompatActivity) : this(YUVCConfig(activity))

    /** Context 解耦：Service / Application 等可只传 Context，需权限 UI 时请同时设置 [YUVCConfig.activity] */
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

    private data class PendingRecord(val outputPath: String, val listener: YUVCRecordListener?)

    private inner class AssemblyFrameWorker(private val assembly: Assembly) {
        private val capacity = config.frameQueueCapacity.coerceAtLeast(1)
        private val channel = Channel<ByteArray>(
            capacity,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
        private var consumerJob: Job? = null

        /** 无预览视图时拍照取最后一帧 */
        @Volatile
        var lastNv21: ByteArray? = null

        fun start() {
            stop()
            consumerJob = frameScope.launch {
                for (data in channel) {
                    if (!isActive) break
                    dispatchFrame(data)
                }
            }
        }

        fun offer(nv21: ByteArray) {
            lastNv21 = nv21
            channel.trySend(nv21)
        }

        private fun dispatchFrame(data: ByteArray) {
            assembly.yuvcListener?.result(data)
            assembly.bitmapYListener?.let { listener ->
                val bitmap = if (config.useRenderScriptForBitmap) {
                    nv21ToBitmap(data, assembly.width, assembly.height, requireContext())
                } else {
                    nv21ToBitmap(data, assembly.width, assembly.height)
                }
                listener.value(bitmap)
            }
        }

        fun stop() {
            consumerJob?.cancel()
            consumerJob = null
            lastNv21 = null
            while (channel.tryReceive().isSuccess) { /* drain */
            }
        }
    }

    // region 添加摄像头（默认 API 保持不变）

    fun add(assembly: Assembly) {
        mergeOrAdd(assembly) { initCamera(it) }
    }

    fun add(pId: Int, mCameraView: UVCCameraTextureView?) {
        add(CameraKey.legacy(pId), mCameraView, null, null, null)
    }

    fun add(pId: Int, mCameraView: UVCCameraTextureView?, yUvcListener: YUVCListener?) {
        add(CameraKey.legacy(pId), mCameraView, yUvcListener, null, null)
    }

    fun add(pId: Int, mCameraView: UVCCameraTextureView?, width: Int, height: Int, bitmapYListener: BitmapListener?) {
        val cam = YUVCCameraConfig.defaults().setPreviewSize(width, height)
        add(CameraKey.legacy(pId), mCameraView, null, bitmapYListener, cam)
    }

    /** 指定 vendorId + productId，避免同型号多摄像头冲突 */
    @JvmOverloads
    fun add(
        vendorId: Int,
        productId: Int,
        mCameraView: UVCCameraTextureView?,
        yUvcListener: YUVCListener? = null,
        bitmapYListener: BitmapListener? = null,
        cameraConfig: YUVCCameraConfig? = null,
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
            return
        }
        onNew(assembly)
        assemblies.add(assembly)
    }

    /** 更新已注册摄像头的预览参数（修改分辨率会重建 Handler，短暂断流） */
    @JvmOverloads
    fun setCameraConfig(key: CameraKey, cameraConfig: YUVCCameraConfig, reinit: Boolean = true) {
        val assembly = findAssembly(key) ?: return
        assembly.applyConfig(cameraConfig)
        applyMirror(assembly)
        if (reinit && assembly.mHandler != null) {
            initCamera(assembly)
            val device = findUsbDevice(key)
            if (device != null && mUSBMonitor?.hasPermission(device) == true) {
                mUSBMonitor?.requestPermission(device)
            }
        }
    }

    // endregion

    // region 监听 / 生命周期

    fun setListener(pId: Int, yUvcListener: YUVCListener?) {
        findAssembly(CameraKey.legacy(pId))?.yuvcListener = yUvcListener
    }

    fun setListener(pId: Int, width: Int, height: Int, bitmapYListener: BitmapListener?) {
        val a = findAssembly(CameraKey.legacy(pId)) ?: return
        a.bitmapYListener = bitmapYListener
        a.width = width
        a.height = height
    }

    fun setDeviceListener(listener: YUVCDeviceListener?) {
        config.deviceListener = listener
    }

    fun setErrorListener(listener: YUVCErrorListener?) {
        config.errorListener = listener
    }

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
            }
        } catch (t: Throwable) {
            Log.e(TAG, "打开摄像头失败${t.message}")
        }
    }

    fun onStop(pId: Int) = onStop(pId, -1)

    fun onStop(pId: Int, vendorId: Int) {
        try {
            val key = if (vendorId < 0) CameraKey.legacy(pId) else CameraKey(vendorId, pId)
            stopRecording(key)
            findAssembly(key)?.mHandler?.close()
        } catch (t: Throwable) {
            Log.e(TAG, "停止摄像头失败${t.message}")
        }
    }

    fun onStop() {
        activityResumed.set(false)
        try {
            stopAllRecording()
            for (item in assemblies) {
                item.mHandler?.close()
                val view = item.mUVCCameraView
                if (view != null && !item.isOnPause) {
                    view.onPause()
                    item.isOnPause = true
                }
            }
            mUSBMonitor?.unregister()
        } catch (t: Throwable) {
            Log.e(TAG, "停止摄像头失败${t.message}")
        }
    }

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

    // region 状态查询

    fun isOpened(pId: Int): Boolean = isOpened(CameraKey.legacy(pId))

    fun isOpened(key: CameraKey): Boolean = findAssembly(key)?.mHandler?.isOpened == true

    fun isPreviewing(pId: Int): Boolean = isPreviewing(CameraKey.legacy(pId))

    fun isPreviewing(key: CameraKey): Boolean = findAssembly(key)?.mHandler?.isPreviewing == true

    fun isRunSuccess(pId: Int): Boolean = findAssembly(CameraKey.legacy(pId))?.runSuccess == true

    fun isRunSuccess(key: CameraKey): Boolean = findAssembly(key)?.runSuccess == true

    fun getPreviewSize(pId: Int): IntArray? = getPreviewSize(CameraKey.legacy(pId))

    fun getPreviewSize(key: CameraKey): IntArray? {
        val h = findAssembly(key)?.mHandler ?: return null
        return intArrayOf(h.width, h.height)
    }

    fun getAssemblyState(pId: Int): YUVCAssemblyState? = getAssemblyState(CameraKey.legacy(pId))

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
    fun getPreviewFps(pId: Int): Float = getPreviewFps(CameraKey.legacy(pId))

    fun getPreviewFps(key: CameraKey): Float {
        val view = findAssembly(key)?.mUVCCameraView as? UVCCameraTextureView ?: return 0f
        return view.fps
    }

    fun getSupportedSizeJson(pId: Int): String? = getSupportedSizeJson(CameraKey.legacy(pId))

    fun getSupportedSizeJson(key: CameraKey): String? = findAssembly(key)?.mHandler?.supportedSize

    fun getSupportedSizeList(pId: Int): List<Size>? = getSupportedSizeList(CameraKey.legacy(pId))

    @Suppress("RETURN_TYPE_MISMATCH_ON_OVERRIDE")
    fun getSupportedSizeList(key: CameraKey): List<Size>? =
        findAssembly(key)?.mHandler?.supportedSizeList?.toList()

    // endregion

    // region 拍照

    companion object {
        var showLog: Boolean = false
        private const val TAG = "YUVC"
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
    fun captureStill(pId: Int, outputPath: String? = null, listener: YUVCPhotoListener? = null) {
        captureStill(CameraKey.legacy(pId), outputPath, listener)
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
                delay(100)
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
                val data = frameWorkers[assemblyKeyOf(assembly)]?.lastNv21
                if (data == null) {
                    notifyPhotoError(key, listener, IllegalStateException("尚无可用帧"))
                    return@launch
                }
                val bitmap = if (config.useRenderScriptForBitmap) {
                    nv21ToBitmap(data, assembly.width, assembly.height, requireContext())
                } else {
                    nv21ToBitmap(data, assembly.width, assembly.height)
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

    // region 图像调节

    fun isControlSupported(pId: Int, flag: Int): Boolean =
        isControlSupported(CameraKey.legacy(pId), flag)

    fun isControlSupported(key: CameraKey, flag: Int): Boolean =
        findAssembly(key)?.mHandler?.checkSupportFlag(flag.toLong()) == true

    fun getBrightness(pId: Int): Int = getBrightness(CameraKey.legacy(pId))

    fun getBrightness(key: CameraKey): Int =
        findAssembly(key)?.mHandler?.getValue(UVCCamera.PU_BRIGHTNESS) ?: 0

    fun setBrightness(pId: Int, value: Int): Int = setBrightness(CameraKey.legacy(pId), value)

    fun setBrightness(key: CameraKey, value: Int): Int =
        findAssembly(key)?.mHandler?.setValue(UVCCamera.PU_BRIGHTNESS, value) ?: value

    fun getContrast(pId: Int): Int = getContrast(CameraKey.legacy(pId))

    fun getContrast(key: CameraKey): Int =
        findAssembly(key)?.mHandler?.getValue(UVCCamera.PU_CONTRAST) ?: 0

    fun setContrast(pId: Int, value: Int): Int = setContrast(CameraKey.legacy(pId), value)

    fun setContrast(key: CameraKey, value: Int): Int =
        findAssembly(key)?.mHandler?.setValue(UVCCamera.PU_CONTRAST, value) ?: value

    fun resetBrightness(pId: Int): Int = resetBrightness(CameraKey.legacy(pId))

    fun resetBrightness(key: CameraKey): Int =
        findAssembly(key)?.mHandler?.resetValue(UVCCamera.PU_BRIGHTNESS) ?: 0

    fun resetContrast(pId: Int): Int = resetContrast(CameraKey.legacy(pId))

    fun resetContrast(key: CameraKey): Int =
        findAssembly(key)?.mHandler?.resetValue(UVCCamera.PU_CONTRAST) ?: 0

    /**
     * 预览镜像：0 正常，1 水平，2 垂直，3 双向（修改 TextureView scale）。
     */
    fun setMirror(pId: Int, mirrorMode: Int) {
        val a = findAssembly(CameraKey.legacy(pId)) ?: return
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

    fun isRecording(pId: Int): Boolean = isRecording(CameraKey.legacy(pId))

    fun isRecording(key: CameraKey): Boolean = findAssembly(key)?.mHandler?.isRecording == true

    fun hasPendingRecording(pId: Int): Boolean = hasPendingRecording(CameraKey.legacy(pId))

    fun hasPendingRecording(key: CameraKey): Boolean = pendingRecords.containsKey(keyStr(key))

    @JvmOverloads
    fun startRecording(pId: Int, outputPath: String, listener: YUVCRecordListener? = null): Boolean =
        startRecording(CameraKey.legacy(pId), outputPath, listener)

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

    fun stopRecording(pId: Int) = stopRecording(CameraKey.legacy(pId))

    fun stopRecording(key: CameraKey) {
        cancelPendingRecording(key)
        findAssembly(key)?.mHandler?.stopRecording()
    }

    // endregion

    // region USB / 权限 / 重连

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

    /**
     * 检查未成功启动的路由并 [reStart]。[maxAttempts]、[intervalMs] 未传时使用 [YUVCConfig] 中的值。
     */
    @JvmOverloads
    fun autoRestart(millisecond: Int = config.autoRestartIntervalMs, maxAttempts: Int = config.autoRestartMaxAttempts) {
        frameScope.launch {
            repeat(maxAttempts.coerceAtLeast(1)) { attempt ->
                delay(millisecond.toLong())
                if (config.autoRestartOnlyWhenResumed && !activityResumed.get()) return@launch
                for (item in assemblies) {
                    if (!item.runSuccess) {
                        config.errorListener?.onAutoRestart(item.getCameraKey(), attempt + 1)
                        reStart(item.pId, item.vendorId)
                        delay(millisecond.toLong())
                    }
                }
            }
        }
    }

    fun reStart(pId: Int) = reStart(pId, -1)

    fun reStart(pId: Int, vendorId: Int) {
        try {
            val key = if (vendorId < 0) CameraKey.legacy(pId) else CameraKey(vendorId, pId)
            val item = findAssembly(key) ?: return
            onStop(pId, vendorId)
            mUSBMonitor?.unregister()
            mUSBMonitor?.register()
            val view = item.mUVCCameraView
            if (view != null && item.isOnPause) {
                view.onResume()
                item.isOnPause = false
            }
        } catch (t: Throwable) {
            Log.e(TAG, "重启摄像头失败${t.message}")
            config.errorListener?.onError(
                if (vendorId < 0) CameraKey.legacy(pId) else CameraKey(vendorId, pId),
                t as? Exception ?: Exception(t),
            )
        }
    }

    /**
     * 在超时时间内等待 [Assembly.runSuccess]，供启动检测使用。
     */
    suspend fun awaitReady(key: CameraKey, timeoutMs: Long = 10_000, pollMs: Long = 200): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (findAssembly(key)?.runSuccess == true) return true
            delay(pollMs)
        }
        return findAssembly(key)?.runSuccess == true
    }

    fun remove(pId: Int) = remove(CameraKey.legacy(pId))

    fun remove(key: CameraKey) {
        stopRecording(key)
        clearRecordCallback(key)
        val assembly = findAssembly(key)
        stopFrameWorker(assembly)
        releaseOffscreen(assembly)
        assembly?.mHandler?.close()
        assembly?.mHandler?.release()
        assembly?.mHandler = null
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
            assembly.runSuccess = true
            if (assembly.yuvcListener != null || assembly.bitmapYListener != null) {
                frameWorkers[assemblyKeyOf(assembly)]?.offer(arr)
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
                val st = item.mUVCCameraView?.surfaceTexture ?: return
                handler.startPreview(Surface(st))
            }
        }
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

    fun findAssembly(pId: Int): Assembly? = findAssembly(CameraKey.legacy(pId))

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

    private fun startRecordingNow(key: CameraKey, outputPath: String, listener: YUVCRecordListener?) {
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
                    clearRecordCallback(key)
                }
            }

            override fun onError(e: Exception) {
                runOnUi {
                    config.errorListener?.onError(key, e)
                    recordListeners[k]?.onError(e)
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
                delay(500)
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
        runOnUi { startRecordingNow(key, pending.outputPath, pending.listener) }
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

    private fun deviceMatches(device: UsbDevice, assembly: Assembly): Boolean =
        CameraKey.from(device).let { key ->
            if (assembly.vendorId < 0) device.productId == assembly.pId
            else key.vendorId == assembly.vendorId && key.productId == assembly.pId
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

    private val mOnDeviceConnectListener: USBMonitor.OnDeviceConnectListener =
        object : USBMonitor.OnDeviceConnectListener {
            override fun onAttach(device: UsbDevice) {
                if (showLog) Log.v(TAG, "设备onAttach:$device")
                runOnUi { config.deviceListener?.onAttach(device) }
                var isFound = false
                for (item in assemblies) {
                    if (deviceMatches(device, item)) isFound = true
                }
                if (isFound) mUSBMonitor?.requestPermission(device)
            }

            override fun onConnect(device: UsbDevice, ctrlBlock: USBMonitor.UsbControlBlock?, createNew: Boolean) {
                if (showLog) Log.v(TAG, "设备onConnect:$device")
                runOnUi {
                    config.deviceListener?.onConnect(device)
                    for (item in assemblies) {
                        if (!deviceMatches(device, item)) continue
                        try {
                            startPreviewForAssembly(item, ctrlBlock)
                            tryStartPendingRecording(item.getCameraKey())
                        } catch (t: Throwable) {
                            Log.e(TAG, "打开摄像头失败${t.message}")
                            config.errorListener?.onOpenFailed(
                                item.getCameraKey(),
                                t as? Exception ?: Exception(t),
                            )
                        }
                    }
                }
            }

            override fun onDisconnect(device: UsbDevice, ctrlBlock: USBMonitor.UsbControlBlock?) {
                if (showLog) Log.v(TAG, "设备onDisconnect:$device")
                runOnUi {
                    config.deviceListener?.onDisconnect(device)
                    for (item in assemblies) {
                        if (!deviceMatches(device, item)) continue
                        if (item.mHandler == null) {
                            Log.e(TAG, "onDisconnect: mHandler=null")
                            return@runOnUi
                        }
                        try {
                            item.mHandler?.close()
                        } catch (t: Throwable) {
                            Log.e(TAG, "断开摄像头失败${t.message}")
                        }
                    }
                }
            }

            override fun onDettach(device: UsbDevice?) {
                if (showLog) Log.v(TAG, "摄像头已断开:$device")
                runOnUi {
                    if (device != null) config.deviceListener?.onDetach(device)
                    if (config.showDetachToast && device != null) {
                        val ctx = config.getContext()
                        if (ctx != null) {
                            Toast.makeText(ctx, "摄像头已断开", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }

            override fun onCancel(device: UsbDevice?) {
                if (showLog) Log.v(TAG, "设备onCancel:$device")
                if (device != null) runOnUi { config.deviceListener?.onCancel(device) }
            }
        }

    // endregion
}
