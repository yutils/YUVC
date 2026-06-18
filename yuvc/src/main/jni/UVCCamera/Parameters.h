/*
 * UVC摄像头
 * 用于在非 Root 的 Android 设备上访问 UVC 网络摄像头
 *
 * Copyright (c) 2014-2017 saki t_saki@serenegiant.com
 * Copyright (c) 2026 yujing 3373217@qq.com
 *
 * 文件名： Parameters.h
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 *
 * All files in the folder are under this Apache License, Version 2.0.
 * Files in the jni/libjpeg, jni/libusb, jin/libuvc, jni/rapidjson folder may have a different license, see the respective files.
*/
#ifndef PARAMETERS_H_
#define PARAMETERS_H_

#pragma interface

#include "libUVCCamera.h"

class UVCDiags {
private:
public:
	UVCDiags();
	~UVCDiags();
	char *getDescriptions(const uvc_device_handle_t *deviceHandle);
	char *getCurrentStream(const uvc_stream_ctrl_t *ctrl);
	char *getSupportedSize(const uvc_device_handle_t *deviceHandle);
};

#endif /* PARAMETERS_H_ */
