package com.yujing.uvc;


import com.serenegiant.usbcameracommon.UVCCameraHandler;
import com.serenegiant.widget.CameraViewInterface;

/**
 * 摄像头类组件
 *
 * @author yujing 2021年5月14日13:10:08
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