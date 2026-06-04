package com.yujing.uvc

/** 错误与自动重连通知 */
interface YUVCErrorListener {
    fun onOpenFailed(key: CameraKey, error: Exception)
    fun onError(key: CameraKey, error: Exception)
    fun onAutoRestart(key: CameraKey, attempt: Int)
}
