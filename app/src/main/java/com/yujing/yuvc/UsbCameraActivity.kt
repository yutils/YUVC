package com.yujing.yuvc

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.Surface
import android.view.View
import android.widget.PopupMenu
import android.widget.SeekBar
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.serenegiant.glutils.IRendererCommon
import com.serenegiant.usb.Size
import com.serenegiant.usb.UVCCamera
import com.serenegiant.widget.CameraViewInterface
import com.yujing.base.YBaseActivity
import com.yujing.utils.YScreenUtil
import com.yujing.uvc.CameraKey
import com.yujing.uvc.RecordDirOption
import com.yujing.uvc.SegmentedRecordListener
import com.yujing.uvc.SegmentedRecordSession
import com.yujing.uvc.YUVC
import com.yujing.uvc.YUVC.Companion.buildSegmentedRecordFile
import com.yujing.uvc.YUVC.Companion.defaultVideoFileName
import com.yujing.uvc.YUVC.Companion.getRecordDirectoryOptions
import com.yujing.uvc.YUVCCameraConfig.Companion.defaults
import com.yujing.uvc.YUVCConfig
import com.yujing.uvc.YUVCDeviceListenerAdapter
import com.yujing.uvc.YUVCErrorListenerAdapter
import com.yujing.uvc.YUVCPhotoListener
import com.yujing.yuvc.databinding.ActivityUsbCameraBinding
import com.yujing.yuvc.databinding.DialogAdjustImageBinding
import com.yujing.yuvc.databinding.DialogRecordSaveBinding
import com.yujing.yuvc.utils.TestUvcHelper
import com.yujing.yuvc.utils.TestUvcHelper.CameraSlot
import com.yujing.yuvc.utils.TestUvcHelper.findSlotForDevice
import com.yujing.yuvc.utils.TestUvcHelper.keyFrom
import com.yujing.yuvc.utils.TestUvcHelper.listSlots
import java.io.File
import java.lang.ref.WeakReference

/**
 * 全屏 UVC 摄像头播放页：
 * - 默认横屏；无设备时显示「未检测到摄像头」，插入即自动开播
 * - 右上角半透明设置按钮弹出菜单：分辨率 / 切换摄像头 / 调节画面 / 拍照 / 录制
 * - 全局单例：同时最多存在一个实例，重复启动会复用已有页面
 */
class UsbCameraActivity : YBaseActivity<ActivityUsbCameraBinding>(R.layout.activity_usb_camera) {

    override fun onCreate(savedInstanceState: Bundle?) {
        val existing = instanceRef?.get()
        if (existing != null && existing !== this && !existing.isFinishing) {
            launch(this)
            finish()
            return
        }
        instanceRef = WeakReference(this)
        super.onCreate(savedInstanceState)
    }

    private var yuvc: YUVC? = null
    private var cameraKey: CameraKey? = null
    private var usbDevice: UsbDevice? = null
    private var cameraSlots: List<CameraSlot> = emptyList()
    private var currentSlotIndex = 0

    // 当前预览分辨率；打开页面默认 DEFAULT_W/H
    private var previewWidth: Int = DEFAULT_W
    private var previewHeight: Int = DEFAULT_H

    /** 用户手动切换过分辨率后，本 Activity 存活期间保持该偏好（拔插/重连仍优先使用） */
    private var userPreferredWidth: Int? = null
    private var userPreferredHeight: Int? = null

    private var segmentedRecordSession: SegmentedRecordSession? = null
    private var recordingStartMs: Long = 0L
    private val mainHandler = Handler(Looper.getMainLooper())

    /** 递增以作废尚未执行的 applyBestResolution 延迟任务（切换摄像头时） */
    private var applyResolutionGeneration = 0

    /** setCameraConfig 重建预览时忽略随之而来的 USB onDisconnect */
    private var applyingResolution = false

    /** 防止 onStart / onSurfaceCreated 重复 requestPermission 导致连上立刻断开 */
    private var permissionRequestInFlight = false

    /** 当前路由已物理断开，等待重插（可能是另一台摄像头） */
    private var routeDisconnected = false

    /** 录像中切换摄像头：先停录保存，完成后再执行切换 */
    private var pendingSwitchAfterRecordStop = false

    /** 调节弹窗 */
    var dlg: AlertDialog? = null

    /** 录制弹窗 */
    var dialog: AlertDialog? = null

    private val recordingTick: Runnable = object : Runnable {
        override fun run() {
            // 注意：onStartRecording 回调在 CameraThread 上异步触发，recording 标志
            // 可能晚于 tick 首次执行；所以无条件刷新并 re-post，由 onStopRecording / stopRecording 中的
            // removeCallbacks 统一停止 tick。
            val elapsed = (System.currentTimeMillis() - recordingStartMs) / 1000
            binding.tvRecordingTime.text = "REC ${YUVC.formatRecordDuration(elapsed)}"
            mainHandler.postDelayed(this, 500)
        }
    }

    private val deviceListener = object : YUVCDeviceListenerAdapter() {
        override fun onAttach(device: UsbDevice) {
            if (keyFrom(device) == null) return
            if (isCurrentDevicePreviewing(device)) {
                hideStatusHint()
                return
            }
            val intended = usbDevice
            if (intended != null && intended.deviceId != device.deviceId && !routeDisconnected) {
                return
            }
            bindAttachedDevice(device)
        }

        override fun onConnect(device: UsbDevice) {
            permissionRequestInFlight = false
            routeDisconnected = false
            val intended = usbDevice
            if (intended != null && intended.deviceId != device.deviceId) {
                return
            }
            syncRouteFromDevice(device)
            if (cameraKey == null) {
                tryBindFirstAvailable()
                return
            }
            hideStatusHint()
            scheduleApplyBestResolution(0)
        }

        override fun onDisconnect(device: UsbDevice) {
            permissionRequestInFlight = false
            if (applyingResolution) return
            if (!matchesCurrentRouteOnDisconnect(device)) return
            val key = cameraKey ?: return
            val assembly = yuvc?.findAssembly(key) ?: return
            if (!assembly.awaitingReconnect) return
            routeDisconnected = true
            applyResolutionGeneration++
            if (isRecording()) stopRecording()
            binding.cameraView.postDelayed({
                if (routeDisconnected && !isRoutePreviewing()) {
                    showStatusHint("未检测到摄像头")
                }
            }, 150)
        }

        override fun onDetach(device: UsbDevice) {
            if (applyingResolution) return
            if (!matchesCurrentRouteOnDisconnect(device)) return
            val key = cameraKey ?: return
            if (yuvc?.findAssembly(key)?.awaitingReconnect != true) return
            routeDisconnected = true
            showStatusHint("未检测到摄像头")
        }
    }

    private fun scheduleApplyBestResolution(attempt: Int) {
        if (attempt >= 6) return
        val gen = applyResolutionGeneration
        binding.cameraView.postDelayed({
            if (gen != applyResolutionGeneration || cameraKey == null) return@postDelayed
            val y = yuvc ?: return@postDelayed
            val key = cameraKey!!
            val raw = y.getSupportedSizeList(key)
            if (raw.isNullOrEmpty()) {
                scheduleApplyBestResolution(attempt + 1)
                return@postDelayed
            }
            // 预览尚未真正启动时不要 remove+add，否则会把刚拉起的流拆掉
            if (!y.isOpened(key) || y.getPreviewSize(key) == null) {
                scheduleApplyBestResolution(attempt + 1)
                return@postDelayed
            }
            applyPreferredResolution()
        }, 400L + attempt * 300L)
    }

    /** 拔出事件：设备对象与断开前记录一致即可 */
    private fun matchesCurrentRouteOnDisconnect(device: UsbDevice): Boolean {
        if (cameraKey == null) return false
        usbDevice?.let { known ->
            if (known.deviceName == device.deviceName || known.deviceId == device.deviceId) return true
        }
        val boundName = cameraKey?.let { yuvc?.findAssembly(it)?.boundDeviceName }
        if (!boundName.isNullOrEmpty()) return device.deviceName == boundName
        return routeDisconnected && cameraKey!!.matches(device)
    }

    /** 将当前路由同步到实际连上的物理设备（含拔掉 A 换上 B） */
    private fun syncRouteFromDevice(device: UsbDevice): Boolean {
        cameraSlots = listSlots(yuvc ?: return false)
        val slot = findSlotForDevice(cameraSlots, device) ?: return false
        val intended = usbDevice
        if (intended != null && intended.deviceId != device.deviceId) {
            return false
        }
        cameraKey = slot.key
        usbDevice = device
        currentSlotIndex = slot.index
        bindAssemblyToTargetDevice(device)
        return true
    }

    /**
     * 插入设备时绑定：重连原路由、换插另一台摄像头、或首次绑定。
     */
    private fun bindAttachedDevice(device: UsbDevice) {
        val intended = usbDevice
        if (intended != null && intended.deviceId != device.deviceId && !routeDisconnected) {
            return
        }
        cameraSlots = listSlots(yuvc ?: return)
        val slot = findSlotForDevice(cameraSlots, device)
            ?: run {
                if (cameraSlots.isNotEmpty() && (cameraKey == null || routeDisconnected)) {
                    cameraSlots.first()
                } else {
                    return
                }
            }
        val assembly = cameraKey?.let { yuvc?.findAssembly(it) }
        val switchedDevice = usbDevice?.deviceId != device.deviceId
        val needRebind = cameraKey == null
                || routeDisconnected
                || assembly?.awaitingReconnect == true
                || switchedDevice
                || cameraKey != slot.key
        if (!needRebind) {
            usbDevice = device
            if (isCurrentDevicePreviewing(device)) {
                hideStatusHint()
                return
            }
            rebindCurrentRoute()
            requestPermissionWhenSurfaceReady()
            return
        }
        val previousKey = cameraKey
        cameraKey = slot.key
        usbDevice = slot.device
        currentSlotIndex = cameraSlots.indexOf(slot).coerceAtLeast(0)
        routeDisconnected = false
        rebindCurrentRoute()
        requestPermissionWhenSurfaceReady()
    }

    override fun init() {
        val config = YUVCConfig(this).apply {
            // 页面自行在 Surface 就绪后 requestPermission，避免与库内 tryAutoReconnect 重复
            autoReconnectOnHotPlug = false
            showDetachToast = false
            clearPreviewOnDisconnect = true
            errorListener = object : YUVCErrorListenerAdapter() {
                override fun onOpenFailed(key: CameraKey, error: Exception) {
                    runOnUiThread {
                        permissionRequestInFlight = false
                        val msg = error.message ?: error.javaClass.simpleName
                        showStatusHint("摄像头打开失败：$msg")
                        Toast.makeText(this@UsbCameraActivity, "摄像头打开失败：$msg", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        yuvc = YUVC(config).also { it.setDeviceListener(deviceListener) }
        binding.btBack.setOnClickListener { finish() }
        binding.btSettings.setOnClickListener { showSettingsMenu(it) }
    }

    /**
     * 窗口焦点改变监听
     */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) YScreenUtil.setImmersive(this, true)
    }

    /**
     * TextureView 的 Surface 在 onStart 之后才就绪；过早 requestPermission 会导致
     * [YUVC] startPreview 因 surfaceTexture==null 直接 return，页面一直黑屏。
     */
    private val cameraSurfaceCallback = object : CameraViewInterface.Callback {
        override fun onSurfaceCreated(view: CameraViewInterface, surface: Surface) {
            requestPermissionWhenSurfaceReady()
        }

        override fun onSurfaceChanged(view: CameraViewInterface, surface: Surface, width: Int, height: Int) {}

        override fun onSurfaceDestroy(view: CameraViewInterface, surface: Surface) {}
    }

    private fun ensureCameraPermission(): Boolean {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            return true
        }
        ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), REQ_CAMERA)
        return false
    }

    private fun requestPermissionWhenSurfaceReady(force: Boolean = false) {
        if (!ensureCameraPermission()) return
        val device = usbDevice ?: return
        val y = yuvc ?: return
        val view = binding.cameraView
        if (force) permissionRequestInFlight = false
        val requestOnce: () -> Unit = {
            if ((!permissionRequestInFlight || force) && !isFinishing) {
                permissionRequestInFlight = true
                y.ensureUsbMonitorRegistered()
                y.requestPermission(device)
            }
        }
        if (view.hasSurface() && view.surfaceTexture != null) {
            requestOnce.invoke()
            return
        }
        var attempts = 0
        val retry = object : Runnable {
            override fun run() {
                if (isFinishing || usbDevice == null || yuvc == null) return
                val v = binding.cameraView
                if (v.hasSurface() && v.surfaceTexture != null) {
                    requestOnce.invoke()
                    return
                }
                if (++attempts < 40) {
                    v.postDelayed(this, 50)
                } else {
                    requestOnce.invoke()
                }
            }
        }
        view.post(retry)
    }

    /** 枚举设备并更新 cameraKey / usbDevice；无设备时可选显示占位 */
    private fun refreshCameraPresence(showPlaceholderWhenEmpty: Boolean = true) {
        cameraSlots = listSlots(yuvc ?: return)
        if (cameraSlots.isEmpty()) {
            cameraKey = null
            usbDevice = null
            if (showPlaceholderWhenEmpty && !isRoutePreviewing()) {
                showStatusHint("未检测到摄像头")
            }
            return
        }
        val preserved = usbDevice?.let { findSlotForDevice(cameraSlots, it) }
        val slot = preserved ?: cameraSlots.first()
        cameraKey = slot.key
        usbDevice = slot.device
        currentSlotIndex = slot.index
        if (!routeDisconnected || isRoutePreviewing()) hideStatusHint()
    }

    private fun isRoutePreviewing(): Boolean {
        val key = cameraKey ?: return false
        val y = yuvc ?: return false
        return y.isPreviewing(key) || y.isOpened(key)
    }

    private fun isCurrentDevicePreviewing(device: UsbDevice): Boolean {
        if (routeDisconnected) return false
        val key = cameraKey ?: return false
        if (!key.matches(device)) return false
        if (usbDevice?.deviceId != device.deviceId) return false
        return isRoutePreviewing()
    }

    /** 预览已起来但 onConnect 未隐藏提示时的兜底 */
    private fun scheduleHideHintWhenPreviewing(attempt: Int = 0) {
        if (attempt >= 30) return
        binding.cameraView.postDelayed({
            if (routeDisconnected) return@postDelayed
            if (isRoutePreviewing()) {
                hideStatusHint()
                return@postDelayed
            }
            scheduleHideHintWhenPreviewing(attempt + 1)
        }, if (attempt == 0) 200L else 100L)
    }

    private fun startPreviewIfReady() {
        refreshCameraPresence(showPlaceholderWhenEmpty = true)
        if (cameraKey == null) return
        rebindCurrentRoute()
        requestPermissionWhenSurfaceReady()
        scheduleHideHintWhenPreviewing()
    }

    /** 注册路由并申请权限；须在 [onStart]（yuvc.onStart 之后）或 Surface 就绪后调用 */
    private fun tryBindFirstAvailable() {
        startPreviewIfReady()
    }

    /** 单预览页仅允许一路占用 [binding.cameraView]，切换前须卸掉其它路由 */
    private fun detachAllRoutes(y: YUVC) {
        y.assemblies.toList().forEach { assembly ->
            assembly.mHandler?.stopPreview(false)
            assembly.mHandler?.close()
            y.remove(assembly.getCameraKey())
        }
    }

    /** 与「切换摄像头」相同：remove 后重新 add，避免 mergeOrAdd 残留坏状态 */
    private fun rebindCurrentRoute() {
        val key = cameraKey ?: return
        val y = yuvc ?: return
        applyResolutionGeneration++
        detachAllRoutes(y)
        bindCurrentCamera()
        usbDevice?.let { bindAssemblyToTargetDevice(it) }
    }

    /** 同型号多摄像头时，让 YUVC 按物理设备路径连接，而非 VID/PID 的第一个匹配项 */
    private fun bindAssemblyToTargetDevice(device: UsbDevice) {
        val key = keyFrom(device) ?: return
        yuvc?.findAssembly(key)?.let { assembly ->
            assembly.boundDeviceName = device.deviceName
            assembly.boundDeviceId = device.deviceId
            assembly.awaitingReconnect = false
        }
    }

    /** 右下角状态提示，不遮挡预览画面 */
    private fun showStatusHint(text: String) {
        binding.let {
            it.tvPlaceholder.text = text
            it.tvPlaceholder.visibility = View.VISIBLE
        }
    }

    private fun hideStatusHint() {
        binding.tvPlaceholder.visibility = View.GONE
    }

    private fun bindCurrentCamera() {
        val key = cameraKey ?: return
        val y = yuvc ?: return
        val cfg = defaults().setPreviewSize(previewWidth, previewHeight)
        cfg.previewFormat = UVCCamera.FRAME_FORMAT_MJPEG
        cfg.bandwidthFactor = 0.5f
        y.add(key, binding.cameraView, null, null, cfg)
        y.setCameraViewCallback(key, cameraSurfaceCallback)
    }

    /**
     * 连接就绪后应用目标分辨率：
     * - 未手动切换过：默认 1280×720（不支持则取设备最大）
     * - 已手动切换过：优先用户选择；不支持则回落 1280×720（再不支持则取最大）
     *
     * 与手动「切换分辨率」相同，走 [YUVC.setCameraConfig] 重建预览，避免热插拔时 remove+add 竞态黑屏。
     */
    private fun applyPreferredResolution() {
        val key = cameraKey ?: return
        val y = yuvc ?: return
        val raw = y.getSupportedSizeList(key) ?: return
        if (raw.isEmpty()) return
        val sortedDesc = raw
            .distinctBy { it.width to it.height }
            .sortedWith(
                compareByDescending<Size> { it.width.toLong() * it.height }
                    .thenByDescending { it.width }
                    .thenByDescending { it.height }
            )
        val (target, fellBackFromUserPreference) = resolveTargetSize(sortedDesc)
        val current = y.getPreviewSize(key)
        if (current != null && current[0] == target.width && current[1] == target.height) {
            previewWidth = target.width
            previewHeight = target.height
            return
        }
        previewWidth = target.width
        previewHeight = target.height
        val cfg = defaults().setPreviewSize(target.width, target.height)
        cfg.previewFormat = UVCCamera.FRAME_FORMAT_MJPEG
        cfg.bandwidthFactor = 0.5f
        applyingResolution = true
        try {
            y.setCameraConfig(key, cfg, true)
            if (fellBackFromUserPreference) {
                val prefW = userPreferredWidth
                val prefH = userPreferredHeight
                if (prefW != null && prefH != null) {
                    Toast.makeText(
                        this,
                        "当前摄像头不支持 ${prefW}×${prefH}，已切换为 ${target.width}×${target.height}",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        } finally {
            binding.cameraView.postDelayed({ applyingResolution = false }, 800)
        }
    }

    private data class ResolvedSize(val size: Size, val fellBackFromUserPreference: Boolean)

    private fun resolveTargetSize(sortedDesc: List<Size>): ResolvedSize {
        val prefW = userPreferredWidth
        val prefH = userPreferredHeight
        if (prefW != null && prefH != null) {
            sortedDesc.firstOrNull { it.width == prefW && it.height == prefH }?.let {
                return ResolvedSize(it, false)
            }
            sortedDesc.firstOrNull { it.width == DEFAULT_W && it.height == DEFAULT_H }?.let {
                return ResolvedSize(it, true)
            }
            return ResolvedSize(sortedDesc.first(), true)
        }
        val best = sortedDesc.firstOrNull { it.width == DEFAULT_W && it.height == DEFAULT_H }
            ?: sortedDesc.first()
        return ResolvedSize(best, false)
    }

    private fun showSettingsMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menuInflater.inflate(R.menu.menu_usb_camera, popup.menu)
        // 录制菜单项文字按状态切换
        popup.menu.findItem(R.id.menu_record)?.title = if (isRecording()) "停止录制" else "录制"
        // 没有摄像头时禁用大部分选项
        val enabled = cameraKey != null
        popup.menu.findItem(R.id.menu_resolution)?.isEnabled = enabled
        popup.menu.findItem(R.id.menu_switch_camera)?.isEnabled = enabled && cameraSlots.size > 1
        val key = cameraKey
        popup.menu.findItem(R.id.menu_restart)?.isEnabled =
            enabled && key != null && yuvc?.isRestarting(key) != true
        popup.menu.findItem(R.id.menu_adjust)?.isEnabled = enabled
        popup.menu.findItem(R.id.menu_capture)?.isEnabled = enabled
        popup.menu.findItem(R.id.menu_record)?.isEnabled = enabled
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.menu_resolution -> {
                    showResolutionPicker(); true
                }

                R.id.menu_switch_camera -> {
                    switchToNextCameraOrPlaceholder(); true
                }

                R.id.menu_restart -> {
                    restartCamera(); true
                }

                R.id.menu_adjust -> {
                    showAdjustDialog(); true
                }

                R.id.menu_capture -> {
                    captureStill(); true
                }

                R.id.menu_record -> {
                    toggleRecording(); true
                }

                else -> false
            }
        }
        popup.show()
    }

    // region 分辨率
    private fun showResolutionPicker() {
        val key = cameraKey ?: return
        val y = yuvc ?: return
        TestUvcHelper.pickResolution(this, y, key) { size -> applyResolution(size) }
    }

    private fun applyResolution(size: Size) {
        val key = cameraKey ?: return
        val y = yuvc ?: return
        applyResolutionGeneration++
        userPreferredWidth = size.width
        userPreferredHeight = size.height
        previewWidth = size.width
        previewHeight = size.height
        val cfg = defaults().setPreviewSize(size.width, size.height)
        cfg.previewFormat = UVCCamera.FRAME_FORMAT_MJPEG
        cfg.bandwidthFactor = 0.5f
        applyingResolution = true
        try {
            y.setCameraConfig(key, cfg, true)
        } finally {
            binding.cameraView.postDelayed({ applyingResolution = false }, 800)
        }
        Toast.makeText(this, "已切换分辨率: ${size.width}×${size.height}", Toast.LENGTH_SHORT).show()
    }
    // endregion

    // region 切换摄像头
    private fun switchToNextCameraOrPlaceholder() {
        if (isRecording()) {
            pendingSwitchAfterRecordStop = true
            stopRecording()
            Toast.makeText(this, "正在保存录像，随后切换摄像头…", Toast.LENGTH_SHORT).show()
            return
        }
        performCameraSwitch(stoppedRecording = false)
    }

    private fun performCameraSwitch(stoppedRecording: Boolean) {
        applyResolutionGeneration++
        permissionRequestInFlight = false
        val y = yuvc ?: return
        cameraSlots = listSlots(y)
        if (cameraSlots.isEmpty()) {
            cameraKey = null
            usbDevice = null
            showStatusHint("未检测到摄像头")
            return
        }
        routeDisconnected = false
        currentSlotIndex = (currentSlotIndex + 1) % cameraSlots.size
        val slot = cameraSlots[currentSlotIndex]
        detachAllRoutes(y)
        binding.cameraView.clearPreview()
        cameraKey = slot.key
        usbDevice = slot.device
        bindCurrentCamera()
        bindAssemblyToTargetDevice(slot.device)
        requestPermissionWhenSurfaceReady(force = true)
        scheduleApplyBestResolution(0)
        val suffix = if (stoppedRecording) "，录制已停止" else ""
        Toast.makeText(
            this,
            "已切换摄像头 ${currentSlotIndex + 1}/${cameraSlots.size}  ${slot.device.deviceName}$suffix",
            Toast.LENGTH_SHORT,
        ).show()
    }

    private fun onPendingSwitchAfterRecordFinished() {
        if (!pendingSwitchAfterRecordStop) return
        pendingSwitchAfterRecordStop = false
        performCameraSwitch(stoppedRecording = true)
    }
    // endregion

    // region 重启摄像头
    private fun restartCamera() {
        val key = cameraKey ?: return
        val y = yuvc ?: return
        if (y.isRestarting(key)) {
            Toast.makeText(this, "正在重启摄像头", Toast.LENGTH_SHORT).show()
            return
        }
        if (isRecording()) stopRecording()
        routeDisconnected = false
        permissionRequestInFlight = false
        applyResolutionGeneration++
        hideStatusHint()
        y.reStart(key)
        Toast.makeText(this, "正在重启摄像头", Toast.LENGTH_SHORT).show()
        scheduleApplyBestResolution(0)
        scheduleHideHintWhenPreviewing()
    }
    // endregion

    // region 调节画面
    private fun showAdjustDialog() {
        if (dlg != null && dlg!!.isShowing) return
        val key = cameraKey ?: return
        val y = yuvc ?: return
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_adjust_image, null, false)
        val b = DialogAdjustImageBinding.bind(view)
        var brightnessSupported: Boolean
        var contrastSupported: Boolean
        b.btMirrorNormal.setOnClickListener { y.setMirror(key, IRendererCommon.MIRROR_NORMAL) }
        b.btMirrorH.setOnClickListener { y.setMirror(key, IRendererCommon.MIRROR_HORIZONTAL) }
        b.btMirrorV.setOnClickListener { y.setMirror(key, IRendererCommon.MIRROR_VERTICAL) }

        dlg = AlertDialog.Builder(this)
            .setTitle("调节画面")
            .setView(view)
            .setNegativeButton("关闭", null)
            .create()
        dlg?.setOnShowListener {
            brightnessSupported = y.isControlSupported(key, UVCCamera.PU_BRIGHTNESS)
            contrastSupported = y.isControlSupported(key, UVCCamera.PU_CONTRAST)
            if (brightnessSupported) {
                try {
                    val v0 = y.getBrightness(key)
                    b.tvBrightness.text = "亮度：$v0"
                    b.sbBrightness.progress = v0.coerceIn(0, 255)
                } catch (_: Exception) {
                    b.tvBrightness.text = "亮度：不支持"
                    b.sbBrightness.isEnabled = false
                }
            } else {
                b.tvBrightness.text = "亮度：设备不支持"
                b.sbBrightness.isEnabled = false
            }
            if (contrastSupported) {
                try {
                    val v0 = y.getContrast(key)
                    b.tvContrast.text = "对比度：$v0"
                    b.sbContrast.progress = v0.coerceIn(0, 255)
                } catch (_: Exception) {
                    b.tvContrast.text = "对比度：不支持"
                    b.sbContrast.isEnabled = false
                }
            } else {
                b.tvContrast.text = "对比度：设备不支持"
                b.sbContrast.isEnabled = false
            }
            b.sbBrightness.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser && brightnessSupported) {
                        val v = y.setBrightness(key, progress)
                        b.tvBrightness.text = "亮度：$v"
                    }
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
            b.sbContrast.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser && contrastSupported) {
                        val v = y.setContrast(key, progress)
                        b.tvContrast.text = "对比度：$v"
                    }
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        dlg?.show()
    }
    // endregion

    // region 拍照
    private fun captureStill() {
        val key = cameraKey ?: return
        val y = yuvc ?: return
        if (!y.isOpened(key)) {
            Toast.makeText(this, "摄像头未就绪", Toast.LENGTH_SHORT).show()
            return
        }
        val dir = getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES)
        val out = YUVC.buildPhotoFile(dir, YUVC.defaultPhotoFileName())
        if (out == null) {
            Toast.makeText(this, "无法创建文件", Toast.LENGTH_SHORT).show()
            return
        }
        y.captureStill(key, out.absolutePath, object : YUVCPhotoListener {
            override fun onCaptureSuccess(outputPath: String) {
                runOnUiThread {
                    Toast.makeText(this@UsbCameraActivity, "已保存：$outputPath", Toast.LENGTH_LONG).show()
                }
            }

            override fun onCaptureError(error: Exception) {
                runOnUiThread {
                    Toast.makeText(this@UsbCameraActivity, "拍照失败：${error.message}", Toast.LENGTH_LONG).show()
                }
            }
        })
    }
    // endregion

    // region 录制
    private fun isRecording(): Boolean = segmentedRecordSession?.isActive() == true

    private fun toggleRecording() {
        if (isRecording()) stopRecording() else showRecordSaveDialog()
    }

    private fun showRecordSaveDialog() {
        val key = cameraKey ?: return
        val y = yuvc ?: return
        if (!y.isOpened(key)) {
            Toast.makeText(this, "摄像头未就绪", Toast.LENGTH_SHORT).show()
            return
        }
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_record_save, null, false)
        val b = DialogRecordSaveBinding.bind(view)
        val dirs = getRecordDirectoryOptions(this)
        val labels = dirs.map { it.label }.toTypedArray()
        b.spDir.adapter = android.widget.ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        b.spDir.setSelection(0)
        b.etFileName.setText(defaultVideoFileName())
        SegmentedRecordSession.bindSegmentMinuteSpinner(b.spSegmentMinutes, this)

        dialog = AlertDialog.Builder(this)
            .setView(view)
            .setCancelable(true)
            .create()
        b.btCancel.setOnClickListener { dialog?.dismiss() }
        b.btStart.setOnClickListener {
            val dirOpt: RecordDirOption = dirs.getOrNull(b.spDir.selectedItemPosition) ?: dirs[0]
            val baseName = b.etFileName.text.toString()
            val segmentMinutes = SegmentedRecordSession.readSegmentMinutes(b.spSegmentMinutes)
            if (buildSegmentedRecordFile(dirOpt.directory, baseName, 1) == null) {
                Toast.makeText(this, "无法创建文件", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            dialog?.dismiss()
            startSegmentedRecording(dirOpt.directory, baseName, segmentMinutes)
        }
        dialog?.show()
    }

    private fun startSegmentedRecording(directory: File, baseFileName: String, segmentMinutes: Int) {
        val key = cameraKey ?: return
        val y = yuvc ?: return
        recordingStartMs = System.currentTimeMillis()
        binding.tvRecordingTime.text = "REC 00:00"
        binding.layoutRecordingIndicator.visibility = View.VISIBLE
        mainHandler.post(recordingTick)
        segmentedRecordSession = SegmentedRecordSession.start(
            mainHandler,
            y,
            key,
            directory,
            baseFileName,
            segmentMinutes,
            object : SegmentedRecordListener {
                override fun onRecordingStarted() {
                    Toast.makeText(
                        this@UsbCameraActivity,
                        "开始录制，每 ${segmentMinutes} 分钟自动分段",
                        Toast.LENGTH_SHORT,
                    ).show()
                }

                override fun onSegmentStarted(segmentIndex: Int, outputPath: String) {}

                override fun onSegmentSaved(segmentIndex: Int, outputPath: String) {}

                override fun onRecordingStopped(savedSegments: List<String>) {
                    mainHandler.removeCallbacks(recordingTick)
                    binding.layoutRecordingIndicator.visibility = View.GONE
                    segmentedRecordSession = null
                    val msg = formatSavedSegmentsMessage(savedSegments)
                    Toast.makeText(this@UsbCameraActivity, msg, Toast.LENGTH_LONG).show()
                    onPendingSwitchAfterRecordFinished()
                }

                override fun onError(e: Exception) {
                    mainHandler.removeCallbacks(recordingTick)
                    binding.layoutRecordingIndicator.visibility = View.GONE
                    segmentedRecordSession = null
                    Toast.makeText(
                        this@UsbCameraActivity,
                        "录制失败：${e.message}",
                        Toast.LENGTH_LONG,
                    ).show()
                    onPendingSwitchAfterRecordFinished()
                }
            },
        )
    }

    private fun formatSavedSegmentsMessage(paths: List<String>): String {
        if (paths.isEmpty()) return "录制已结束"
        val names = paths.map { File(it).name }
        return if (names.size == 1) {
            "已保存：${names[0]}"
        } else {
            "已保存 ${names.size} 个文件：\n" + names.joinToString("\n")
        }
    }

    private fun stopRecording() {
        mainHandler.removeCallbacks(recordingTick)
        binding.layoutRecordingIndicator.visibility = View.GONE
        segmentedRecordSession?.stop()
    }
    // endregion

    // region 生命周期
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_CAMERA && grantResults.isNotEmpty()
            && grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            startPreviewIfReady()
        } else if (requestCode == REQ_CAMERA) {
            showStatusHint("需要相机权限才能预览")
            Toast.makeText(this, "请授予相机权限后重试", Toast.LENGTH_LONG).show()
        }
    }

    override fun onStart() {
        super.onStart()
        permissionRequestInFlight = false
        routeDisconnected = false
        yuvc?.onStart()
        if (ensureCameraPermission()) {
            startPreviewIfReady()
        }
    }

    override fun onStop() {
        permissionRequestInFlight = false
        if (isRecording()) stopRecording()
        yuvc?.onStop()
        super.onStop()
    }

    override fun finish() {
        super.finish()
        dlg?.dismiss()
        dialog?.dismiss()
    }

    override fun onDestroy() {
        if (instanceRef?.get() === this) {
            instanceRef = null
        }
        mainHandler.removeCallbacks(recordingTick)
        pendingSwitchAfterRecordStop = false
        segmentedRecordSession?.stop()
        segmentedRecordSession = null
        yuvc?.onDestroy()
        super.onDestroy()
    }

    // endregion

    companion object {
        @Volatile
        private var instanceRef: WeakReference<UsbCameraActivity>? = null

        /** 是否已有实例在运行（未 finish） */
        @JvmStatic
        fun isRunning(): Boolean {
            val act = instanceRef?.get() ?: return false
            return !act.isFinishing
        }

        /**
         * 启动全屏 UVC 页。若已在运行则将其置于前台，不创建新实例。
         */
        @JvmStatic
        fun launch(context: Context) {
            val intent = Intent(context, UsbCameraActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
        }

        /** 打开页面时的默认分辨率；用户手动切换后由 [userPreferredWidth]/[userPreferredHeight] 保持 */
        private const val DEFAULT_W = 1280
        private const val DEFAULT_H = 720
        private const val REQ_CAMERA = 1001
    }
}
