package com.yujing.yuvc

import android.hardware.usb.UsbDevice
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.serenegiant.usb.Size
import com.serenegiant.usb.UVCCamera
import com.yujing.base.JBaseActivity
import com.yujing.uvc.CameraKey
import com.yujing.uvc.YUVC
import com.yujing.uvc.YUVCCameraConfig.Companion.defaults
import com.yujing.uvc.YUVCConfig
import com.yujing.uvc.YUVCDeviceListenerAdapter
import com.yujing.uvc.YUVCErrorListenerAdapter
import com.yujing.yuvc.TestUvcHelper.deviceInfo
import com.yujing.yuvc.TestUvcHelper.firstDevice
import com.yujing.yuvc.TestUvcHelper.keyFrom
import com.yujing.yuvc.databinding.ActivityTest01Binding
import kotlin.math.min

/**
 * 测试：YUVCConfig、CameraKey、连接/权限回调、状态查询、FPS、支持分辨率。
 */
class TestActivity01 : JBaseActivity<ActivityTest01Binding?>(R.layout.activity_test01) {
    private var yuvc: YUVC? = null
    private var cameraKey: CameraKey? = null
    private var usbDevice: UsbDevice? = null
    private val handler = Handler(Looper.getMainLooper())
    private val logBuf = StringBuilder()

    private val statusTick: Runnable = object : Runnable {
        override fun run() {
            refreshStatus()
            handler.postDelayed(this, 1000)
        }
    }

    override fun init() {
        val config = YUVCConfig(this)
        config.showDetachToast = false
        config.deviceListener = object : YUVCDeviceListenerAdapter() {
            override fun onAttach(device: UsbDevice) {
                appendLog("onAttach")
            }

            override fun onConnect(device: UsbDevice) {
                appendLog("onConnect")
            }

            override fun onDisconnect(device: UsbDevice) {
                appendLog("onDisconnect")
            }

            override fun onDetach(device: UsbDevice) {
                appendLog("onDetach")
            }

            override fun onCancel(device: UsbDevice) {
                appendLog("onCancel 权限拒绝")
            }
        }
        config.errorListener = object : YUVCErrorListenerAdapter() {
            override fun onOpenFailed(key: CameraKey, error: Exception) {
                appendLog("onOpenFailed: " + error.message)
            }

            override fun onError(key: CameraKey, error: Exception) {
                appendLog("onError: " + error.message)
            }
        }

        yuvc = YUVC(config)

        val devices = yuvc!!.usbDevice
        usbDevice = firstDevice(devices)
        cameraKey = keyFrom(usbDevice)
        binding!!.tvDevice.setText("设备：\n" + deviceInfo(usbDevice))

        if (cameraKey == null) {
            Toast.makeText(this, "未检测到 UVC 摄像头", Toast.LENGTH_LONG).show()
            return
        }

        val camCfg = defaults()
            .setPreviewSize(640, 480)
        camCfg.previewFormat = UVCCamera.FRAME_FORMAT_MJPEG
        camCfg.bandwidthFactor = 0.5f

        yuvc!!.add(cameraKey!!, binding!!.cameraView, null, null, camCfg)

        binding!!.btBack.setOnClickListener({ v -> finish() })

        binding!!.btPermission.setOnClickListener({ v ->
            if (usbDevice == null || yuvc == null) return@setOnClickListener
            yuvc!!.ensureUsbMonitorRegistered()
            if (yuvc!!.hasPermission(usbDevice!!)) {
                appendLog("已有 USB 权限")
                Toast.makeText(this, "已有 USB 权限", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            appendLog("弹出系统 USB 授权…")
            binding!!.btPermission.post({
                val ok = yuvc!!.requestPermission(usbDevice!!)
                appendLog("requestPermission -> " + ok)
            })
        })

        binding!!.btSupportedSize.setOnClickListener({ v ->
            val sizes: List<Size>? = yuvc!!.getSupportedSizeList(cameraKey!!)
            if (sizes == null || sizes.isEmpty()) {
                val json = yuvc!!.getSupportedSizeJson(cameraKey!!)
                Toast.makeText(this, if (json == null) "请先连接摄像头" else json, Toast.LENGTH_LONG).show()
            } else {
                val sb = StringBuilder("共 " + sizes.size + " 项\n")
                val n = min(sizes.size, 8)
                for (i in 0..<n) {
                    val s = sizes.get(i)
                    sb.append(s.width).append('x').append(s.height).append('\n')
                }
                Toast.makeText(this, sb.toString(), Toast.LENGTH_LONG).show()
            }
        })

        yuvc!!.autoRestart()
    }

    private fun appendLog(line: String?) {
        logBuf.insert(0, line + "\n")
        if (logBuf.length > 2000) logBuf.setLength(2000)
        runOnUiThread(Runnable { binding!!.tvLog.setText(logBuf.toString()) })
    }

    private fun refreshStatus() {
        if (cameraKey == null || yuvc == null) return
        val st = yuvc!!.getAssemblyState(cameraKey!!)
        if (st == null) {
            binding!!.tvStatus.setText("状态：未注册")
            return
        }
        binding!!.tvStatus.setText(
            ("runSuccess=${st.runSuccess} opened=${st.opened} previewing=${st.previewing} recording=${st.recording}\n预览 ${st.previewWidth}x${st.previewHeight}  FPS=${String.format("%.1f", st.previewFps)}  权限=${usbDevice != null && yuvc!!.hasPermission(usbDevice!!)}")
        )
    }

    override fun onStart() {
        super.onStart()
        if (yuvc != null) yuvc!!.onStart()
        handler.post(statusTick)
    }

    override fun onStop() {
        handler.removeCallbacks(statusTick)
        if (yuvc != null) yuvc!!.onStop()
        super.onStop()
    }

    override fun onDestroy() {
        if (yuvc != null) yuvc!!.onDestroy()
        super.onDestroy()
    }
}