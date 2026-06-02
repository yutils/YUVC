package com.yujing.uvc;

/**
 * 获得摄像头抓取的图像
 *
 * @author yujing 3373217@qq.com 2026年06月02日
 */
public interface YUVCListener {
    void result(byte[] data);
}
