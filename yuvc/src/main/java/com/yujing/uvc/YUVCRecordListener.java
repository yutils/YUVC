package com.yujing.uvc;

/**
 * 视频录制回调
 */
public interface YUVCRecordListener {
    void onStartRecording();

    void onStopRecording(String outputPath);

    void onError(Exception e);
}
