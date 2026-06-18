/*
 *  UVC摄像头
 *  用于在非 Root 的 Android 设备上访问 UVC 网络摄像头
 *
 * Copyright (c) 2014-2017 saki t_saki@serenegiant.com
 * Copyright (c) 2026 yujing 3373217@qq.com
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *   You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 *   Unless required by applicable law or agreed to in writing, software
 *   distributed under the License is distributed on an "AS IS" BASIS,
 *   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *   See the License for the specific language governing permissions and
 *   limitations under the License.
 *
 *  All files in the folder are under this Apache License, Version 2.0.
 *  Files in the libjpeg-turbo, libusb, libuvc, rapidjson folder
 *  may have a different license, see the respective files.
 */

package com.serenegiant.usb;

import java.nio.ByteBuffer;

/**
 * UVC摄像头 类的回调接口
 * 若需要 ByteBuffer 帧数据，可通过 UVCCamera#setFrameCallback 使用此回调
 */
public interface IFrameCallback {
    /**
     * 此方法由 native 库通过 JNI 在 UVCCamera#startCapture 同一线程中调用。
     * 可同时使用 UVCCamera#startCapture 与 #setFrameCallback
     * 但为获得更好性能，建议二选一。
     * 也可向 UVCCamera#setFrameCallback 传入像素格式类型。
     * 若此方法耗时过长，可能会丢帧。
     * 使用 NV21 等颜色格式时，本库不会执行色彩空间转换，
     * 仅执行像素格式转换。若需与屏幕显示一致，建议
     * 通过 SurfaceTexture 读取像素，并用 OpenGL ES 2/3 获取图像，
     * 通常比 IFrameCallback 更高效。
     *
     * @param frame this is direct ByteBuffer from JNI layer and you should handle it's byte order and limitation.
     */
    public void onFrame(ByteBuffer frame);
}
