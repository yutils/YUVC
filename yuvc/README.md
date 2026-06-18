# yuvc — UVC 摄像头 Android 库

`com.yujing.uvc` 对 USB UVC 摄像头的封装：多路管理、预览、NV21/Bitmap 取流、MP4 录制、截图、亮度对比度、镜像等。  
核心实现见 **`YUVC.kt`**（含详细 KDoc）。

---

```
//引用
implementation 'com.kotlinx:yuvc:1.1.1'
```
---
## 依赖与权限

### Gradle

```gradle
implementation project(':yuvc')
// 或 implementation files('yuvc-1.1.x.aar') + libs 下 aar
```

本模块已依赖：

- `androidx.appcompat`
- `kotlinx-coroutines-android`
- `libs/*.aar` / `libUVCCamera.so`（JNI）

### AndroidManifest（使用方 App 声明）

```xml
<uses-permission android:name="android.permission.RECORD_AUDIO" />
<uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE" />
```

库自身 Manifest 仅声明上述权限，**不会**自动合并 USB 的 `device-filter`；插拔由 `USBMonitor` 动态枚举（UVC 类设备 239/2）。

---

## 核心类

| 类 | 作用 |
|----|------|
| **YUVC** | 入口：添加路由、生命周期、录制、拍照、权限 |
| **YUVCConfig** | 全局：Toast、帧队列、监听器、自动重连策略 |
| **YUVCCameraConfig** | 单路：分辨率、MJPEG/YUYV、带宽、frameOnly、镜像 |
| **CameraKey** | 设备唯一标识（vendorId + productId） |
| **Assembly** | 单路状态（Handler、View、监听、宽高） |
| **YUVCListener** | NV21 帧回调 `fun interface` |
| **BitmapListener** | Bitmap 帧回调（人脸识别等） |
| **YUVCDeviceListener** | USB 连接/权限事件 |
| **YUVCErrorListener** | 打开失败、自动重连通知 |
| **YUVCRecordListener** | 录制开始/结束/错误 |
| **YUVCPhotoListener** | 拍照结果 |

---

## 快速开始

### 1. 构造

```kotlin
// 推荐：Activity 构造（默认配置）
val yuvc = YUVC(activity)

// 自定义配置
val config = YUVCConfig(activity).apply {
    showDetachToast = false
    frameQueueCapacity = 3
    deviceListener = object : YUVCDeviceListenerAdapter() {
        override fun onConnect(device: UsbDevice) { /* ... */ }
    }
}
val yuvc = YUVC(config)
```

### 2. 注册摄像头

```kotlin
// 方式 A（推荐）：vendorId + productId（多路同型号必用）
val dev = yuvc.usbDevice.firstOrNull() ?: return
val key = CameraKey.from(dev)
val camCfg = YUVCCameraConfig.defaults().setPreviewSize(1280, 720)
yuvc.add(key, binding.cameraView, yuvListener = null, bitmapYListener = null, camCfg)

// 方式 B：NV21 回调
val dev = yuvc.usbDevice.firstOrNull() ?: return
val key = CameraKey.from(dev)
yuvc.add(key, binding.cameraView, yUvcListener = { nv21: ByteArray ->
    // 非主线程！不要直接改 UI
}, bitmapYListener = null, cameraConfig = null)

// 方式 C：Bitmap 回调（人脸识别）
val camCfg = YUVCCameraConfig().apply { width = 640; height = 480 }
yuvc.add(key, binding.cameraView, yuvListener = null, bitmapYListener = { bitmap ->
    // 非主线程
}, cameraConfig = camCfg)

// 方式 D：无界面纯取流
yuvc.addFrameOnly(key, yUvcListener = { data -> }, bitmapYListener = null)
```

### 3. 生命周期（必须）

```kotlin
override fun onStart() {
    super.onStart()
    yuvc.onStart()      // 注册 USB，恢复 TextureView
}

override fun onStop() {
    yuvc.onStop()       // 关闭全部预览、unregister USB
    super.onStop()
}

override fun onDestroy() {
    yuvc.onDestroy()    // 释放全部资源，实例废弃
    super.onDestroy()
}
```

跳页前建议 `onStop()`；`finish()` 前必须 `onDestroy()`。

**单路停止 / 重启**（按钮绑定）：

```kotlin
// 停止指定摄像头（标记 stoppedByUser，10 秒启动检测不会误报）
binding.btStop.setOnClickListener { yuvc.onStop(cameraKey) }

// 重启指定摄像头（清除 stoppedByUser，同步重建 Handler → requestPermission）
binding.btRestart.setOnClickListener { yuvc.reStart(cameraKey) }
```

### 4. 启动检测与自动重连

```kotlin
yuvc.autoRestart()  // 默认 4s 后检查 runSuccess，失败则 reStart

// 协程等待首帧
lifecycleScope.launch {
    val key = CameraKey.from(dev)
    if (yuvc.awaitReady(key, timeoutMs = 10_000)) {
        // 已收到帧
    }
}
```

---

## 录制

```kotlin
val dir = YUVC.getRecordDirectoryOptions(context).firstOrNull()?.directory
val file = YUVC.buildRecordFile(dir, YUVC.defaultVideoFileName()) ?: return

yuvc.startRecording(key, file.absolutePath, object : YUVCRecordListener {
    override fun onStartRecording() {}
    override fun onStopRecording(outputPath: String) {}
    override fun onError(e: Exception) {}
})

yuvc.stopRecording(key)
```

- `recordAudioEnabled = true` 可录麦克风（双路场景慎用）
- 摄像头未 open 时 `startRecording` 返回 `false`，内部排队，连接后自动开录
- 分段录制弹窗中时间分段默认 5 分钟，可在 Spinner 中选择 1-60 分钟

---

## 拍照

```kotlin
val out = YUVC.buildPhotoFile(
    context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
    YUVC.defaultPhotoFileName()
) ?: return

yuvc.captureStill(key, out.absolutePath, object : YUVCPhotoListener {
    override fun onCaptureSuccess(outputPath: String) {}
    override fun onCaptureError(error: Exception) {}
})
```

- 有 **TextureView**：底层 `captureStill` 截屏 PNG  
- **frameOnly**：用最后一帧 NV21 转 Bitmap 保存

---

## 图像调节与镜像

```kotlin
// 须摄像头已 open
if (yuvc.isControlSupported(key, UVCCamera.PU_BRIGHTNESS)) {
    yuvc.setBrightness(key, 128)
}
yuvc.setContrast(key, 128)

// 镜像：0 正常 1 水平 2 垂直 3 双向（改 TextureView scale）
yuvc.setMirror(key, IRendererCommon.MIRROR_HORIZONTAL)
```

---

## 状态查询

```kotlin
yuvc.isOpened(key)
yuvc.isPreviewing(key)
yuvc.isRunSuccess(key)   // 是否已收到至少一帧
yuvc.getPreviewFps(key)   // 无 View 时为 0
yuvc.getAssemblyState(key)
yuvc.getSupportedSizeList(key)  // 须已 connect
```

---

## USB 权限

```kotlin
yuvc.ensureUsbMonitorRegistered()  // onStop 之后申请权限前调用
if (!yuvc.hasPermission(device)) {
    yuvc.requestPermission(device)  // 系统弹窗
}
```

Attach 时已对已注册路由自动 `requestPermission`；手动点击申请前请确保已 `onStart()` 或 `ensureUsbMonitorRegistered()`。

---

## Java 调用说明

- `YUVC`、`Assembly`、`CameraKey` 等带 `@JvmField` / `@JvmStatic`，字段名与旧版一致（如 `assembly.pId`、`getUsbDevice()`）。
- `YUVCListener`、`BitmapListener` 为 Kotlin `fun interface`，Java 8+ 可用 lambda。
- 适配器：`YUVCDeviceListenerAdapter`、`YUVCErrorListenerAdapter`。

```java
YUVC yuvc = new YUVC(this);
CameraKey key = CameraKey.from(device);
// 简单调用
yuvc.add(key, textureView, null, null, null);

// 或手动配置 Assembly
Assembly assembly = new Assembly();
assembly.vendorId = device.getVendorId();
assembly.pId = device.getProductId();
assembly.mUVCCameraView = textureView;
assembly.bitmapYListener = bitmap -> { /* 后台线程 */ };
yuvc.add(assembly);

// 单路停止 / 重启
yuvc.onStop(key);    // 标记 stoppedByUser
yuvc.reStart(key);   // 清除标记，立即重建
```

---

## YUVCConfig 字段说明

| 字段 | 默认 | 说明 |
|------|------|------|
| showDetachToast | true | 拔出设备 Toast |
| frameQueueCapacity | 3 | 帧队列；满则丢最旧 |
| useRenderScriptForBitmap | false | Bitmap 回调用 RS 转换 |
| notifyMediaScanner | true | 拍照/录制后扫描媒体库 |
| autoRestartIntervalMs | 4000 | 自动重连间隔 |
| autoRestartMaxAttempts | 1 | 自动重连轮数 |
| autoRestartOnlyWhenResumed | false | 仅前台重连 |

---

## YUVCCameraConfig 字段说明

| 字段 | 默认 | 说明 |
|------|------|------|
| width / height | 640 / 480 | 预览与取流分辨率 |
| previewFormat | MJPEG | 或 `UVCCamera.FRAME_FORMAT_YUYV` |
| bandwidthFactor | 0.5f | USB 带宽因子 |
| encoderType | 1 | 录制编码器类型 |
| frameOnly | false | true 时不要 TextureView |
| mirrorMode | 0 | 与 setMirror 一致 |

修改分辨率请 `setCameraConfig(key, cfg, reinit = true)`，会短暂断流。

---

## 注意事项

### 线程

| 场景 | 线程 |
|------|------|
| USB onConnect / initCamera / 预览启动 | **主线程** |
| YUVCListener / BitmapListener | **Default 协程** |
| 录制/拍照回调 | **主线程**（已 post） |

在帧回调里做重型识别请再投递到业务线程池；**禁止**在回调里同步 `runOnUiThread` 死等。

### 设备匹配

- `Assembly.vendorId == -1`：只比较 `productId`（兼容旧代码）
- 多路摄像头：add 时写入真实 `vendorId`，使用 `CameraKey.from(device)`

### 生命周期与 USB

- `onStop()` → `USBMonitor.unregister()`，未 `onStart` 时调用 `requestPermission` 可能无响应，须 `ensureUsbMonitorRegistered()`
- `onDestroy()` 后不要复用同一 `YUVC` 实例

### 性能

- Bitmap 每帧转换成本高；能直接用 NV21 的算法优先 `YUVCListener`
- 队列丢帧时 `runSuccess` 仍为 true，但业务可能不是「每一帧都处理」

### 录制

- 双路 USB 摄像头同时录制建议关闭 `recordAudioEnabled`
- 自定义路径须可写；可用 `buildRecordFile` 校验

### 布局

- `UVCCameraTextureView` 建议 `layout_gravity="center"`，保持宽高比
- `aspectRatio` 由库按 width/height 自动设置

---

## 打包产物

```bash
gradlew :yuvc:assembleRelease
gradlew :yuvc:makeJar   # 输出 build/libs/yuvc-x.x.x.jar
```

---

## 版本

当前 `yuvc/build.gradle` 中 `lib_version` 见 `makeJar` 任务配置（如 1.0.5）。

---

## 联系

yujing — 3373217@qq.com
