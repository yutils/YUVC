package com.yujing.yuvc

import android.hardware.usb.UsbDevice
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.serenegiant.usb.Size
import com.serenegiant.usb.UVCCamera
import com.yujing.base.JBaseActivity
import com.yujing.uvc.CameraKey
import com.yujing.uvc.YUVC
import com.yujing.uvc.YUVC.Companion.buildPhotoFile
import com.yujing.uvc.YUVC.Companion.defaultPhotoFileName
import com.yujing.uvc.YUVCCameraConfig.Companion.defaults
import com.yujing.uvc.YUVCConfig
import com.yujing.uvc.YUVCErrorListenerAdapter
import com.yujing.uvc.YUVCListener
import com.yujing.uvc.YUVCPhotoListener
import com.yujing.yuvc.utils.TestUvcHelper.CameraSlot
import com.yujing.yuvc.utils.TestUvcHelper.deviceInfo
import com.yujing.yuvc.utils.TestUvcHelper.firstDevice
import com.yujing.yuvc.utils.TestUvcHelper.keyFrom
import com.yujing.yuvc.utils.TestUvcHelper.listSlots
import com.yujing.yuvc.utils.TestUvcHelper.slotLabel
import com.yujing.yuvc.utils.TestUvcHelper.switchButtonLabel
import com.yujing.yuvc.databinding.ActivityTest03Binding
import com.yujing.yuvc.utils.TestUvcFramePreview
import com.yujing.yuvc.utils.TestUvcHelper
import java.util.concurrent.atomic.AtomicLong

/**
 * 测试：frameOnly 纯取流、awaitReady 轮询、增强 autoRestart、无预览拍照。
 */
class TestActivity03 : JBaseActivity<ActivityTest03Binding?>(R.layout.activity_test03) {
    private var yuvc: YUVC? = null
    private var cameraKey: CameraKey? = null
    private var usbDevice: UsbDevice? = null
    private var cameraSlots: List<CameraSlot> = emptyList()
    private var currentSlotIndex = 0
    private val frameCount = AtomicLong()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var frameListener: YUVCListener

    private val frameUiTick: Runnable = object : Runnable {
        override fun run() {
            binding!!.tvFrames.setText("帧数：" + frameCount.get())
            val st = if (cameraKey != null && yuvc != null)
                yuvc!!.getAssemblyState(cameraKey!!)
            else
                null
            if (st != null) {
                binding!!.tvStatus.setText("runSuccess=" + st.runSuccess + " opened=" + st.opened + " previewing=" + st.previewing)
            }
            handler.postDelayed(this, 500)
        }
    }

    override fun init() {
        val config = YUVCConfig(this)
        config.showDetachToast = false
        config.autoRestartMaxAttempts = 3
        config.autoRestartIntervalMs = 4000
        config.errorListener = object : YUVCErrorListenerAdapter() {
            override fun onAutoRestart(key: CameraKey, attempt: Int) {
                appendLog("autoRestart 第 " + attempt + " 次")
            }
        }
        yuvc = YUVC(config)
        cameraSlots = listSlots(yuvc!!)

        val devices: MutableList<out UsbDevice?> = yuvc!!.usbDevice
        usbDevice = firstDevice(devices)
        cameraKey = keyFrom(usbDevice)

        if (cameraKey == null) {
            Toast.makeText(this, "未检测到 UVC 摄像头", Toast.LENGTH_LONG).show()
            return
        }
        currentSlotIndex = cameraSlots.indexOfFirst { it.key == cameraKey }.coerceAtLeast(0)

        frameListener = YUVCListener { data: ByteArray? ->
            val n = frameCount.incrementAndGet()
            if (n == 1L) {
                val len = data!!.size
                appendLog("首帧 $len bytes")
            }
        }

        updateDeviceLabel()
        bindFrameOnlyForCurrentSlot()

        binding!!.btBack.setOnClickListener({ v -> finish() })
        binding!!.btSwitchCamera.setOnClickListener({ switchToNextCamera() })
        binding!!.btSwitchResolution.setOnClickListener({ showResolutionPicker() })
        binding!!.btPreviewFrame.setOnClickListener({
            val key = cameraKey ?: return@setOnClickListener
            val y = yuvc ?: return@setOnClickListener
            TestUvcFramePreview.captureAndShow(this, y, key)
        })
        updateSwitchButton()

        binding!!.btAwaitReady.setOnClickListener({ v -> pollAwaitReady(10000) })

        binding!!.btCaptureNv21.setOnClickListener({ v ->
            val out = buildPhotoFile(
                getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                defaultPhotoFileName()
            )
            if (out == null) {
                Toast.makeText(this, "无法创建文件", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            yuvc!!.captureStill(cameraKey!!, out.getAbsolutePath(), object : YUVCPhotoListener {
                override fun onCaptureSuccess(outputPath: String) {
                    runOnUiThread(Runnable {
                        appendLog("拍照成功")
                        Toast.makeText(this@TestActivity03, outputPath, Toast.LENGTH_LONG).show()
                    })
                }

                override fun onCaptureError(error: Exception) {
                    runOnUiThread(Runnable { appendLog("拍照失败: " + error.message) })
                }
            })
        })

        binding!!.btAutoRestart.setOnClickListener({ v ->
            appendLog("启动 autoRestart")
            yuvc!!.autoRestart()
        })
    }

    private fun updateDeviceLabel() {
        val slot = cameraSlots.getOrNull(currentSlotIndex)
        val info = deviceInfo(usbDevice)
        val extra = if (slot != null && cameraSlots.isNotEmpty()) {
            "\n" + slotLabel(slot, cameraSlots.size)
        } else ""
        binding!!.tvDevice.text = "$info$extra"
    }

    private fun updateSwitchButton() {
        binding!!.btSwitchCamera.isEnabled = cameraSlots.size > 1
        binding!!.btSwitchCamera.text = switchButtonLabel(currentSlotIndex, cameraSlots.size)
    }

    private fun bindFrameOnlyForCurrentSlot() {
        val key = cameraKey ?: return
        val cfg = defaults().setPreviewSize(640, 480)
        cfg.previewFormat = UVCCamera.FRAME_FORMAT_MJPEG
        cfg.frameOnly = true
        yuvc!!.addFrameOnly(key, frameListener, null, cfg)
    }

    private fun showResolutionPicker() {
        val key = cameraKey ?: return
        val y = yuvc ?: return
        TestUvcHelper.pickResolution(this, y, key) { size -> applyResolution(size) }
    }

    private fun applyResolution(size: Size) {
        val key = cameraKey ?: return
        val y = yuvc ?: return
        val device = usbDevice ?: return
        cameraKey?.let { yuvc?.remove(it) }
        frameCount.set(0)
        binding!!.tvFrames.text = "帧数：0"
        val cfg = defaults().setPreviewSize(size.width, size.height)
        cfg.previewFormat = UVCCamera.FRAME_FORMAT_MJPEG
        cfg.frameOnly = true
        y.addFrameOnly(key, frameListener, null, cfg)
        y.requestPermission(device)
        appendLog("已切换分辨率: ${size.width}x${size.height}")
    }

    private fun switchToNextCamera() {
        if (cameraSlots.size <= 1) return
        cameraSlots = listSlots(yuvc!!)
        if (cameraSlots.isEmpty()) return
        cameraKey?.let { yuvc?.remove(it) }
        frameCount.set(0)
        binding!!.tvFrames.text = "帧数：0"
        currentSlotIndex = (currentSlotIndex + 1) % cameraSlots.size
        val slot = cameraSlots[currentSlotIndex]
        cameraKey = slot.key
        usbDevice = slot.device
        updateDeviceLabel()
        bindFrameOnlyForCurrentSlot()
        yuvc!!.requestPermission(usbDevice!!)
        updateSwitchButton()
        appendLog("切换至摄像头 ${currentSlotIndex + 1}/${cameraSlots.size}")
    }

    private fun pollAwaitReady(timeoutMs: Long) {
        appendLog("等待就绪…")
        val deadline = System.currentTimeMillis() + timeoutMs
        val poll: Runnable = object : Runnable {
            override fun run() {
                if (yuvc != null && cameraKey != null && yuvc!!.isRunSuccess(cameraKey!!)) {
                    appendLog("awaitReady: 成功")
                    Toast.makeText(this@TestActivity03, "摄像头已就绪", Toast.LENGTH_SHORT).show()
                    return
                }
                if (System.currentTimeMillis() >= deadline) {
                    appendLog("awaitReady: 超时")
                    Toast.makeText(this@TestActivity03, "等待超时", Toast.LENGTH_SHORT).show()
                    return
                }
                handler.postDelayed(this, 200)
            }
        }
        handler.post(poll)
    }

    private fun appendLog(line: String?) {
        runOnUiThread(Runnable {
            val old = binding!!.tvLog.getText()
            binding!!.tvLog.setText(line + "\n" + (if (old == null) "" else old))
        })
    }

    override fun onStart() {
        super.onStart()
        if (yuvc != null) yuvc!!.onStart()
        handler.post(frameUiTick)
    }

    override fun onStop() {
        handler.removeCallbacks(frameUiTick)
        if (yuvc != null) yuvc!!.onStop()
        super.onStop()
    }

    override fun onDestroy() {
        if (yuvc != null) yuvc!!.onDestroy()
        super.onDestroy()
    }
}