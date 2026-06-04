package com.yujing.uvc

import android.graphics.Bitmap

/** Bitmap 帧回调（如人脸识别） */
fun interface BitmapListener {
    fun value(bitmap: Bitmap)
}
