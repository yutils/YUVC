package com.yujing.uvc;

/**
 * 获得摄像头抓取的图像
 *
 * @author yujing  2021年5月14日13:09:48
 */
public interface YUVCListener {
    void result(byte[] data);
}
