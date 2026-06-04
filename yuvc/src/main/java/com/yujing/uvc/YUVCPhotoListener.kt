package com.yujing.uvc

/** 拍照结果回调 */
interface YUVCPhotoListener {
    fun onCaptureSuccess(outputPath: String)
    fun onCaptureError(error: Exception)
}
