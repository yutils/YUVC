package com.yujing.uvc

/** 分段录制回调 */
interface SegmentedRecordListener {
    fun onRecordingStarted()
    fun onSegmentStarted(segmentIndex: Int, outputPath: String)
    fun onSegmentSaved(segmentIndex: Int, outputPath: String)
    fun onRecordingStopped(savedSegments: List<String>)
    fun onError(e: Exception)
}
