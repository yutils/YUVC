package com.yujing.yuvc

import android.hardware.usb.UsbDevice
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.widget.Toast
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
import com.yujing.yuvc.TestUvcHelper.deviceInfo
import com.yujing.yuvc.TestUvcHelper.firstDevice
import com.yujing.yuvc.TestUvcHelper.keyFrom
import com.yujing.yuvc.databinding.ActivityTest03Binding
import java.util.concurrent.atomic.AtomicLong

/**
 * 测试：frameOnly 纯取流、awaitReady 轮询、增强 autoRestart、无预览拍照。
 */
class TestActivity03 : JBaseActivity<ActivityTest03Binding?>(R.layout.activity_test03) {
    private var yuvc: YUVC? = null
    private var cameraKey: CameraKey? = null
    private val frameCount = AtomicLong()
    private val handler = Handler(Looper.getMainLooper())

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

        val devices: MutableList<out UsbDevice?> = yuvc!!.usbDevice
        val usbDevice = firstDevice(devices)
        cameraKey = keyFrom(usbDevice)
        binding!!.tvDevice.setText(deviceInfo(usbDevice))

        if (cameraKey == null) {
            Toast.makeText(this, "未检测到 UVC 摄像头", Toast.LENGTH_LONG).show()
            return
        }

        val cfg = defaults().setPreviewSize(640, 480)
        cfg.previewFormat = UVCCamera.FRAME_FORMAT_MJPEG
        cfg.frameOnly = true

        val frameListener = YUVCListener { data: ByteArray? ->
            val n = frameCount.incrementAndGet()
            if (n == 1L) {
                val len = data!!.size
                appendLog("首帧 " + len + " bytes")
            }
        }

        yuvc!!.addFrameOnly(cameraKey!!, frameListener, null, cfg)

        binding!!.btBack.setOnClickListener({ v -> finish() })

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