package com.yujing.uvc

/** [YUVCErrorListener] 空实现 */
open class YUVCErrorListenerAdapter : YUVCErrorListener {
    override fun onOpenFailed(key: CameraKey, error: Exception) {}
    override fun onError(key: CameraKey, error: Exception) {}
    override fun onAutoRestart(key: CameraKey, attempt: Int) {}
}
