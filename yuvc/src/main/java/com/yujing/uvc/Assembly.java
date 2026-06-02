package com.yujing.uvc;


import com.serenegiant.usbcameracommon.UVCCameraHandler;
import com.serenegiant.widget.CameraViewInterface;

/**
 * 摄像头类组件
 *
 * @author yujing 3373217@qq.com 2026年06月02日
 */
public class Assembly {
    public YUVCListener yuvcListener;
    public BitmapListener bitmapYListener;
    public UVCCameraHandler mHandler;
    public CameraViewInterface mUVCCameraView;
    public int pId;//48342
    public boolean isOnPause;
    public boolean runSuccess = false;
    //视频高度
    public int width = 640, height = 480;
}