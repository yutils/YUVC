package com.yujing.uvc

/** 视频录制回调 */
interface YUVCRecordListener {
    fun onStartRecording()
    fun onStopRecording(outputPath: String)
    fun onError(e: Exception)
}
