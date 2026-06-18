package com.yujing.yuvc

import android.content.ClipData
import android.content.ClipboardManager
import android.hardware.usb.UsbDevice
import android.os.Build
import android.widget.RadioGroup
import android.widget.Toast
import com.serenegiant.usb.Size
import com.serenegiant.usb.UVCCamera
import com.yujing.base.YBaseActivity
import com.yujing.uvc.BitmapListener
import com.yujing.uvc.CameraKey
import com.yujing.uvc.YUVC
import com.yujing.uvc.YUVCCameraConfig.Companion.defaults
import com.yujing.uvc.YUVCListener
import com.yujing.yuvc.databinding.ActivityTest04Binding
import com.yujing.yuvc.stream.MjpegHttpStreamer
import com.yujing.yuvc.stream.RtspH264Streamer
import com.yujing.yuvc.stream.StreamProtocol
import com.yujing.yuvc.stream.UvcStreamPublisher
import com.yujing.yuvc.utils.TestUvcHelper
import com.yujing.yuvc.utils.TestUvcHelper.CameraSlot
import com.yujing.yuvc.utils.TestUvcHelper.deviceInfo
import com.yujing.yuvc.utils.TestUvcHelper.findSlotForDevice
import com.yujing.yuvc.utils.TestUvcHelper.firstDevice
import com.yujing.yuvc.utils.TestUvcHelper.keyFrom
import com.yujing.yuvc.utils.TestUvcHelper.listSlots
import com.yujing.yuvc.utils.TestUvcHelper.slotLabel
import com.yujing.yuvc.utils.TestUvcHelper.switchButtonLabel

/**
 * 测试：UVC 预览 + 局域网推流（HTTP MJPEG / RTSP H.264），VLC 打开网络串流播放。
 */
class TestActivity04 : YBaseActivity<ActivityTest04Binding>(R.layout.activity_test04) {

    private var yuvc: YUVC? = null
    private var cameraKey: CameraKey? = null
    private var usbDevice: UsbDevice? = null
    private var cameraSlots: List<CameraSlot> = emptyList()
    private var currentSlotIndex = 0

    private var previewWidth: Int = 1280
    private var previewHeight: Int = 720

    private var publisher: UvcStreamPublisher? = null
    private var streaming = false
    private val httpBitmapListener = BitmapListener { bitmap ->
        if (!streaming) return@BitmapListener
        publisher?.onBitmapFrame(bitmap)
    }

    private val rtspNv21Listener = YUVCListener { nv21 ->
        if (!streaming || nv21 == null) return@YUVCListener
        publisher?.onNv21Frame(nv21)
    }

    override fun init() {
        yuvc = YUVC(this)
        cameraSlots = listSlots(yuvc!!)
        usbDevice = firstDevice(yuvc!!.usbDevice)
        cameraKey = keyFrom(usbDevice)

        if (cameraKey == null) {
            Toast.makeText(this, "未检测到 UVC 摄像头", Toast.LENGTH_LONG).show()
            binding.tvStatus.text = "状态：无设备"
            return
        }
        currentSlotIndex = findSlotForDevice(cameraSlots, usbDevice!!)?.index ?: 0
        updateDeviceLabel()
        bindCameraForCurrentSlot()

        binding.btBack.setOnClickListener { finish() }
        binding.btSwitchCamera.setOnClickListener { switchToNextCamera() }
        binding.btSwitchResolution.setOnClickListener { showResolutionPicker() }
        binding.btStartStream.setOnClickListener { toggleStreaming() }
        binding.btCopyUrl.setOnClickListener { copyStreamUrl() }
        updateStreamControls()
        binding.rgStreamFormat.setOnCheckedChangeListener { _: RadioGroup?, _ ->
            updateHintForProtocol()
        }
        updateSwitchButton()
        updateHintForProtocol()

        yuvc!!.autoRestart()
    }

    private fun selectedProtocol(): StreamProtocol {
        return if (binding.rbRtsp.isChecked) StreamProtocol.RTSP_H264 else StreamProtocol.HTTP_MJPEG
    }

    private fun updateHintForProtocol() {
        binding.tvHint.text =
            "手机与电脑同一 WiFi。\n${selectedProtocol().vlcHint}"
    }

    private fun bindCameraForCurrentSlot() {
        val key = cameraKey ?: return
        val cfg = defaults().setPreviewSize(previewWidth, previewHeight)
        cfg.previewFormat = UVCCamera.FRAME_FORMAT_MJPEG
        cfg.bandwidthFactor = 0.5f
        yuvc!!.add(key, binding.cameraView, null, null, cfg)
    }

    private fun showResolutionPicker() {
        val key = cameraKey ?: return
        val y = yuvc ?: return
        TestUvcHelper.pickResolution(this, y, key) { size -> applyResolution(size) }
    }

    private fun applyResolution(size: Size) {
        val key = cameraKey ?: return
        val y = yuvc ?: return
        val resumeStream = streaming
        if (streaming) stopStreaming()
        previewWidth = size.width
        previewHeight = size.height
        val cfg = defaults().setPreviewSize(size.width, size.height)
        cfg.previewFormat = UVCCamera.FRAME_FORMAT_MJPEG
        cfg.bandwidthFactor = 0.5f
        y.setCameraConfig(key, cfg, true)
        Toast.makeText(this, "已切换分辨率: ${size.width}x${size.height}", Toast.LENGTH_SHORT).show()

        if (resumeStream) {
            binding.cameraView.postDelayed({
                if (!isFinishing && cameraKey != null) startStreaming()
            }, 1500)
        }
    }

    private fun updateDeviceLabel() {
        val slot = cameraSlots.getOrNull(currentSlotIndex)
        val info = deviceInfo(usbDevice)
        val extra = if (slot != null && cameraSlots.isNotEmpty()) {
            "\n" + slotLabel(slot, cameraSlots.size)
        } else ""
        binding.tvDevice.text = "设备：\n$info$extra"
    }

    private fun updateSwitchButton() {
        binding.btSwitchCamera.isEnabled = cameraSlots.size > 1
        binding.btSwitchCamera.text = switchButtonLabel(currentSlotIndex, cameraSlots.size)
    }

    private fun setFormatControlsEnabled(enabled: Boolean) {
        binding.rbHttp.isEnabled = enabled
        binding.rbRtsp.isEnabled = enabled
    }

    private fun switchToNextCamera() {
        if (cameraSlots.size <= 1) return
        val resumeStream = streaming
        if (streaming) stopStreaming()

        cameraSlots = listSlots(yuvc!!)
        if (cameraSlots.isEmpty()) return
        cameraKey?.let { yuvc?.remove(it) }
        currentSlotIndex = (currentSlotIndex + 1) % cameraSlots.size
        val slot = cameraSlots[currentSlotIndex]
        cameraKey = slot.key
        usbDevice = slot.device
        updateDeviceLabel()
        bindCameraForCurrentSlot()
        yuvc!!.requestPermission(usbDevice!!)
        updateSwitchButton()
        Toast.makeText(this, "已切换摄像头 ${currentSlotIndex + 1}/${cameraSlots.size}", Toast.LENGTH_SHORT).show()

        if (resumeStream) {
            binding.cameraView.postDelayed({
                if (!isFinishing && cameraKey != null) startStreaming()
            }, 1500)
        }
    }

    private fun toggleStreaming() {
        if (streaming) stopStreaming() else startStreaming()
    }

    private fun updateStreamControls() {
        binding?.let { b ->
            b.btStartStream.text = if (streaming) "停止推流" else "开始推流"
            b.btCopyUrl.isEnabled = streaming
        }
    }

    private fun startStreaming() {
        if (streaming) return
        val key = cameraKey ?: return
        val y = yuvc ?: return

        if (selectedProtocol() == StreamProtocol.RTSP_H264 && Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
            Toast.makeText(this, "RTSP 需要 Android 5.0+", Toast.LENGTH_LONG).show()
            return
        }

        val pub: UvcStreamPublisher = when (selectedProtocol()) {
            StreamProtocol.HTTP_MJPEG -> MjpegHttpStreamer()
            StreamProtocol.RTSP_H264 -> RtspH264Streamer(
                width = previewWidth,
                height = previewHeight,
            )
        }

        val result = pub.start()
        if (!result.ok) {
            Toast.makeText(this, result.message ?: "推流启动失败", Toast.LENGTH_LONG).show()
            pub.stop()
            return
        }

        publisher = pub
        streaming = true
        attachFrameListener(key, y, pub.protocol)

        val url = pub.currentUrl() ?: "—"
        binding.tvStreamUrl.text = url
        binding.tvStatus.text = "状态：${pub.protocol.label} 推流中（等待出帧…）"
        setFormatControlsEnabled(false)
        updateSwitchButton()
        updateStreamControls()

        Toast.makeText(this, "推流已启动", Toast.LENGTH_SHORT).show()
    }

    private fun attachFrameListener(key: CameraKey, y: YUVC, protocol: StreamProtocol) {
        when (protocol) {
            StreamProtocol.HTTP_MJPEG ->
                y.setListener(key, previewWidth, previewHeight, httpBitmapListener)

            StreamProtocol.RTSP_H264 -> {
                y.setListener(key, previewWidth, previewHeight, null)
                y.setListener(key, rtspNv21Listener)
            }
        }
    }

    private fun detachFrameListener() {
        val key = cameraKey ?: return
        yuvc?.setListener(key, previewWidth, previewHeight, null)
        yuvc?.setListener(key, null as YUVCListener?)
    }

    private fun stopStreaming() {
        if (!streaming) return
        streaming = false
        detachFrameListener()
        publisher?.stop()
        publisher = null

        binding.tvStreamUrl.text = "—"
        binding.tvStatus.text = "状态：已停止"
        setFormatControlsEnabled(true)
        updateSwitchButton()
        updateStreamControls()
    }

    private fun copyStreamUrl() {
        val url = binding.tvStreamUrl.text?.toString()?.trim()
        if (url.isNullOrEmpty() || url == "—") {
            Toast.makeText(this, "暂无推流地址", Toast.LENGTH_SHORT).show()
            return
        }
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("uvc_stream_url", url))
        Toast.makeText(this, "已复制到剪贴板", Toast.LENGTH_SHORT).show()
    }

    override fun onStart() {
        super.onStart()
        yuvc?.onStart()
    }

    override fun onStop() {
        stopStreaming()
        yuvc?.onStop()
        super.onStop()
    }

    override fun onDestroy() {
        stopStreaming()
        yuvc?.onDestroy()
        super.onDestroy()
    }
}
