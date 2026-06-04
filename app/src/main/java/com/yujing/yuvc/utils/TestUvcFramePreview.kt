package com.yujing.yuvc.utils

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.yujing.uvc.BitmapListener
import com.yujing.uvc.CameraKey
import com.yujing.uvc.YUVC
import com.yujing.utils.YImageDialog
import java.util.concurrent.atomic.AtomicBoolean

/** 测试页：取一帧 Bitmap 并弹窗预览 */
object TestUvcFramePreview {

    private val capturing = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    /**
     * 通过 [YUVC.setListener] 注册一次性 Bitmap 回调，收到首帧后 [YImageDialog] 预览。
     */
    @JvmStatic
    fun captureAndShow(
        activity: Activity,
        yuvc: YUVC,
        key: CameraKey,
    ) {
        if (!capturing.compareAndSet(false, true)) {
            Toast.makeText(activity, "正在取帧，请稍候", Toast.LENGTH_SHORT).show()
            return
        }
        if (!yuvc.isRunSuccess(key)) {
            capturing.set(false)
            Toast.makeText(activity, "请等待摄像头就绪（runSuccess）", Toast.LENGTH_SHORT).show()
            return
        }
        // 取当前摄像头实际预览尺寸，避免分辨率切换后传入旧尺寸导致 Bitmap 错乱
        val size = yuvc.getPreviewSize(key)
        val width = size?.get(0) ?: 0
        val height = size?.get(1) ?: 0
        if (width <= 0 || height <= 0) {
            capturing.set(false)
            Toast.makeText(activity, "未获取到当前预览尺寸", Toast.LENGTH_SHORT).show()
            return
        }

        val timeout = Runnable {
            if (capturing.compareAndSet(true, false)) {
                Toast.makeText(activity, "取帧超时", Toast.LENGTH_SHORT).show()
            }
        }
        mainHandler.postDelayed(timeout, 5000)

        yuvc.setListener(key, width, height, BitmapListener { bitmap ->
            if (!capturing.compareAndSet(true, false)) return@BitmapListener
            mainHandler.removeCallbacks(timeout)
            activity.runOnUiThread {
                YImageDialog.setDefaultFullScreen(true)
                YImageDialog.show(activity, bitmap)
                Toast.makeText(
                    activity,
                    "预览 ${bitmap.width}×${bitmap.height}",
                    Toast.LENGTH_SHORT,
                ).show()
            }
        })
        Toast.makeText(activity, "等待下一帧…", Toast.LENGTH_SHORT).show()
    }
}
