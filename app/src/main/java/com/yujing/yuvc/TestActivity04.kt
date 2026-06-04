package com.yujing.yuvc

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.hardware.usb.UsbDevice
import android.widget.Toast
import com.serenegiant.usb.UVCCamera
import com.yujing.base.JBaseActivity
import com.yujing.uvc.BitmapListener
import com.yujing.uvc.CameraKey
import com.yujing.uvc.YUVC
import com.yujing.uvc.YUVCCameraConfig.Companion.defaults
import com.yujing.yuvc.TestUvcHelper.deviceInfo
import com.yujing.yuvc.TestUvcHelper.firstDevice
import com.yujing.yuvc.TestUvcHelper.keyFrom
import com.yujing.yuvc.databinding.ActivityTest04Binding
import java.io.ByteArrayOutputStream

/**
 * 测试：UVC 预览 + 局域网 HTTP MJPEG 推流，VLC 打开网络串流播放。
 */
class TestActivity04 : JBaseActivity<ActivityTest04Binding?>(R.layout.activity_test04) {

    companion object {
        private const val STREAM_PORT = 8088
        private const val STREAM_PATH = "/stream"
        private const val PREVIEW_W = 640
        private const val PREVIEW_H = 480
        private const val JPEG_QUALITY = 72
        /** 推流最高帧率间隔（ms） */
        private const val MIN_FRAME_INTERVAL_MS = 50L
    }

    private var yuvc: YUVC? = null
    private var cameraKey: CameraKey? = null
    private var usbDevice: UsbDevice? = null
    private var streamServer: MjpegHttpStreamServer? = null
    private var streaming = false
    private var lastFramePushMs = 0L
    private val jpegBuffer = ByteArrayOutputStream(256 * 1024)

    private val streamBitmapListener = BitmapListener { bitmap ->
        if (!streaming) return@BitmapListener
        val server = streamServer ?: return@BitmapListener
        val now = System.currentTimeMillis()
        if (now - lastFramePushMs < MIN_FRAME_INTERVAL_MS) return@BitmapListener
        lastFramePushMs = now
        val jpeg = bitmapToJpeg(bitmap) ?: return@BitmapListener
        server.updateFrame(jpeg)
    }

    override fun init() {
        yuvc = YUVC(this)
        val devices = yuvc!!.usbDevice
        usbDevice = firstDevice(devices)
        cameraKey = keyFrom(usbDevice)
        binding!!.tvDevice.text = "设备：\n${deviceInfo(usbDevice)}"

        if (cameraKey == null) {
            Toast.makeText(this, "未检测到 UVC 摄像头", Toast.LENGTH_LONG).show()
            binding!!.tvStatus.text = "状态：无设备"
            return
        }

        bindCameraPreview()

        binding!!.btBack.setOnClickListener { finish() }
        binding!!.btStartStream.setOnClickListener { startStreaming() }
        binding!!.btStopStream.setOnClickListener { stopStreaming() }
        binding!!.btCopyUrl.setOnClickListener { copyStreamUrl() }

        yuvc!!.autoRestart()
    }

    private fun bindCameraPreview() {
        val key = cameraKey ?: return
        val cfg = defaults().setPreviewSize(PREVIEW_W, PREVIEW_H)
        cfg.previewFormat = UVCCamera.FRAME_FORMAT_MJPEG
        cfg.bandwidthFactor = 0.5f
        yuvc!!.add(key, binding!!.cameraView, null, null, cfg)
    }

    private fun startStreaming() {
        if (streaming) return
        val key = cameraKey ?: return
        val y = yuvc ?: return

        val ip = LanIpHelper.getLanIpv4()
        if (ip == null) {
            Toast.makeText(this, "无法获取 WiFi IP，请确认已连接局域网", Toast.LENGTH_LONG).show()
            return
        }

        val server = MjpegHttpStreamServer(STREAM_PORT, STREAM_PATH)
        if (!server.start()) {
            Toast.makeText(this, "推流服务启动失败（端口 $STREAM_PORT 可能被占用）", Toast.LENGTH_LONG).show()
            return
        }

        streamServer = server
        streaming = true
        lastFramePushMs = 0L

        y.setListener(key, PREVIEW_W, PREVIEW_H, streamBitmapListener)

        val url = server.streamUrl ?: "http://$ip:$STREAM_PORT$STREAM_PATH"
        binding!!.tvStreamUrl.text = url
        binding!!.tvStatus.text = "状态：推流中（等待摄像头出帧…）"
        binding!!.btStartStream.isEnabled = false
        binding!!.btStopStream.isEnabled = true
        binding!!.btCopyUrl.isEnabled = true

        Toast.makeText(this, "推流已启动，可用 VLC 打开网络串流", Toast.LENGTH_LONG).show()
    }

    private fun stopStreaming() {
        if (!streaming) return
        streaming = false
        val key = cameraKey
        if (key != null) {
            yuvc?.setListener(key, PREVIEW_W, PREVIEW_H, null)
        }
        streamServer?.stop()
        streamServer = null

        binding!!.tvStreamUrl.text = "—"
        binding!!.tvStatus.text = "状态：已停止"
        binding!!.btStartStream.isEnabled = true
        binding!!.btStopStream.isEnabled = false
        binding!!.btCopyUrl.isEnabled = false
        Toast.makeText(this, "推流已停止", Toast.LENGTH_SHORT).show()
    }

    private fun copyStreamUrl() {
        val url = binding!!.tvStreamUrl.text?.toString()?.trim()
        if (url.isNullOrEmpty() || url == "—") {
            Toast.makeText(this, "暂无推流地址", Toast.LENGTH_SHORT).show()
            return
        }
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("uvc_stream_url", url))
        Toast.makeText(this, "已复制到剪贴板", Toast.LENGTH_SHORT).show()
    }

    private fun bitmapToJpeg(bitmap: Bitmap): ByteArray? {
        return try {
            jpegBuffer.reset()
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, jpegBuffer)) {
                return null
            }
            jpegBuffer.toByteArray()
        } catch (_: Exception) {
            null
        }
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
