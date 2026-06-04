package com.yujing.yuvc

import android.hardware.usb.UsbDevice
import android.os.Environment
import android.widget.SeekBar
import android.widget.SeekBar.OnSeekBarChangeListener
import android.widget.Toast
import com.serenegiant.glutils.IRendererCommon
import com.serenegiant.usb.UVCCamera
import com.yujing.base.JBaseActivity
import com.yujing.uvc.CameraKey
import com.yujing.uvc.RecordDirOption
import com.yujing.uvc.YUVC
import com.yujing.uvc.YUVC.Companion.buildPhotoFile
import com.yujing.uvc.YUVC.Companion.defaultPhotoFileName
import com.yujing.uvc.YUVC.Companion.getRecordDirectoryOptions
import com.yujing.uvc.YUVCCameraConfig.Companion.defaults
import com.yujing.uvc.YUVCPhotoListener
import com.yujing.yuvc.TestUvcHelper.firstDevice
import com.yujing.yuvc.TestUvcHelper.keyFrom
import com.yujing.yuvc.databinding.ActivityTest02Binding
import kotlin.math.max
import kotlin.math.min

/**
 * 测试：镜像、亮度/对比度、captureStill 拍照。
 */
class TestActivity02 : JBaseActivity<ActivityTest02Binding?>(R.layout.activity_test02) {
    private var yuvc: YUVC? = null
    private var cameraKey: CameraKey? = null
    private var brightnessSupported = false
    private var contrastSupported = false

    override fun init() {
        yuvc = YUVC(this)
        val devices: MutableList<out UsbDevice?> = yuvc!!.usbDevice
        val usbDevice = firstDevice(devices)
        cameraKey = keyFrom(usbDevice)
        if (cameraKey == null) {
            Toast.makeText(this, "未检测到 UVC 摄像头", Toast.LENGTH_LONG).show()
            binding!!.tvResult.setText("无设备")
            return
        }

        val cfg = defaults().setPreviewSize(640, 480)
        cfg.previewFormat = UVCCamera.FRAME_FORMAT_MJPEG
        yuvc!!.add(cameraKey!!, binding!!.cameraView, null, null, cfg)

        binding!!.btBack.setOnClickListener({ v -> finish() })

        binding!!.btMirrorNormal.setOnClickListener({ v -> yuvc!!.setMirror(cameraKey!!, IRendererCommon.MIRROR_NORMAL) })
        binding!!.btMirrorH.setOnClickListener({ v -> yuvc!!.setMirror(cameraKey!!, IRendererCommon.MIRROR_HORIZONTAL) })
        binding!!.btMirrorV.setOnClickListener({ v -> yuvc!!.setMirror(cameraKey!!, IRendererCommon.MIRROR_VERTICAL) })

        binding!!.sbBrightness.setOnSeekBarChangeListener(object : OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && brightnessSupported) {
                    val v = yuvc!!.setBrightness(cameraKey!!, progress)
                    binding!!.tvBrightness.setText("亮度：" + v)
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
            }
        })

        binding!!.sbContrast.setOnSeekBarChangeListener(object : OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && contrastSupported) {
                    val v = yuvc!!.setContrast(cameraKey!!, progress)
                    binding!!.tvContrast.setText("对比度：" + v)
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
            }
        })

        binding!!.btCapture.setOnClickListener({ v ->
            val dirs: List<RecordDirOption?> = getRecordDirectoryOptions(this)
            val dir = if (dirs.isEmpty()) getExternalFilesDir(Environment.DIRECTORY_PICTURES) else dirs.get(0)!!.directory
            val out = buildPhotoFile(dir, defaultPhotoFileName())
            if (out == null) {
                Toast.makeText(this, "无法创建文件", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            binding!!.tvResult.setText("拍照中…")
            yuvc!!.captureStill(cameraKey!!, out.getAbsolutePath(), object : YUVCPhotoListener {
                override fun onCaptureSuccess(outputPath: String) {
                    runOnUiThread(Runnable { binding!!.tvResult.setText("已保存：\n" + outputPath) })
                }

                override fun onCaptureError(error: Exception) {
                    runOnUiThread(Runnable { binding!!.tvResult.setText("失败：" + error.message) })
                }
            })
        })

        yuvc!!.autoRestart()
    }

    private fun initControlsWhenReady() {
        if (cameraKey == null || yuvc == null) return
        if (!yuvc!!.isOpened(cameraKey!!)) return
        brightnessSupported = yuvc!!.isControlSupported(cameraKey!!, UVCCamera.PU_BRIGHTNESS)
        contrastSupported = yuvc!!.isControlSupported(cameraKey!!, UVCCamera.PU_CONTRAST)
        if (brightnessSupported) {
            try {
                val b = yuvc!!.getBrightness(cameraKey!!)
                binding!!.sbBrightness.setProgress(min(255, max(0, b)))
                binding!!.tvBrightness.setText("亮度：" + b)
            } catch (ignored: Exception) {
                binding!!.tvBrightness.setText("亮度：不支持")
            }
        } else {
            binding!!.tvBrightness.setText("亮度：设备不支持")
        }
        if (contrastSupported) {
            try {
                val c = yuvc!!.getContrast(cameraKey!!)
                binding!!.sbContrast.setProgress(min(255, max(0, c)))
                binding!!.tvContrast.setText("对比度：" + c)
            } catch (ignored: Exception) {
                binding!!.tvContrast.setText("对比度：不支持")
            }
        } else {
            binding!!.tvContrast.setText("对比度：设备不支持")
        }
    }

    override fun onStart() {
        super.onStart()
        if (yuvc != null) {
            yuvc!!.onStart()
            binding!!.cameraView.postDelayed({ this.initControlsWhenReady() }, 1500)
        }
    }

    override fun onStop() {
        if (yuvc != null) yuvc!!.onStop()
        super.onStop()
    }

    override fun onDestroy() {
        if (yuvc != null) yuvc!!.onDestroy()
        super.onDestroy()
    }
}