package com.yujing.uvc

import android.app.Activity
import android.hardware.usb.UsbDevice
import android.util.Log
import android.view.Surface
import android.widget.Toast
import com.serenegiant.usb.DeviceFilter
import com.serenegiant.usb.USBMonitor
import com.serenegiant.usb.UVCCamera
import com.serenegiant.usbcameracommon.AbstractUVCCameraHandler
import com.serenegiant.usbcameracommon.UVCCameraHandler
import com.serenegiant.widget.UVCCameraTextureView
import com.yujing.uvc.Utils.nv21ToBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import android.content.Context
import android.os.Environment
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 摄像头类
 * 跳转到其他类之前调用stop方法，finish之前调用stop方法
 *
 * @author yujing 3373217@qq.com 2026年06月02日
 */
/*
用法
<uses-permission android:name="android.permission.RECORD_AUDIO" />
<uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE" />

implementation fileTree(dir: "libs/uvc", include: ['*.jar', '*.aar'])


JAVA使用:

UVCCameraTextureView surfaceView1;
UVCCameraTextureView surfaceView2;
YUVC yuvc;
yuvc = new YUVC(this);
public void init() {
    //打开摄像头1
    if (yuvc.getUsbDevice().size() > 0) {
        int id = yuvc.getUsbDevice().get(0).getProductId();
        yuvc.add(id, surfaceView1, data -> {

        });
        yuvc.onStart();
        //关闭 yuvc.remove(id)
    }

    //打开摄像头2
    if (yuvc.getUsbDevice().size() > 1) {
        int id = yuvc.getUsbDevice().get(1).getProductId();
        yuvc.add(id, surfaceView2, data -> {

        });
        yuvc.onStart();
        //关闭 yuvc.remove(id)
    }

    // for (Assembly item : yuvc.getAssemblies())
    // " 供应商ID：" + item.getVendorId() + " 设备ID：" + item.getProductId() + " 驱动名称：" + item.getDeviceName()

    //2秒后检查摄像头，没启动成功就重启
    yuvc.autoRestart();

    //10秒后，检查状况
    YDelay.run(1000 * 10, () -> {
        for (Assembly item : yuvc.getAssemblies())
            if (!item.runSuccess) Toast.makeText(this, "摄像头启动失败", Toast.LENGTH_LONG).show();
    });
}

@Override
protected void onStart() {
    super.onStart();
    yuvc.onStart();
}

@Override
protected void onStop() {
    yuvc.onStop();
    super.onStop();
}

@Override
public void finish() {
    yuvc.onStop();
    super.finish();
}

@Override
protected void onDestroy() {
    yuvc.onDestroy();
    super.onDestroy();
}


kotlin使用：

private lateinit var yuvc: YUVC
private var getPictures = false
//初始化摄像头
yuvc = YUVC(this)
if (yuvc.usbDevice.size > 0) {
    val id = yuvc.usbDevice[0].productId
    yuvc.add(id, binding.uvcCtv0);
    yuvc.setListener(id, 640, 480) { bitmap ->
        if (getPictures) {
            getPictures = false
            //拍照
        }
    }
    YDelay.run(1000 * 10) {
        if (yuvc.assemblies.size < 1 || !yuvc.assemblies[0].runSuccess) {
            YTts.play("摄像头启动失败")
            YLog.e("摄像头启动失败")
            show("摄像头启动失败")
        }
    }
    yuvc.autoRestart()
}

 */
class YUVC(private val activity: Activity?) {
    companion object {
        var showLog: Boolean = false
        private const val TAG = "YUVC"
        /** 待处理帧队列上限，超出时丢弃最旧帧 */
        private const val FRAME_QUEUE_CAPACITY = 3
        private val VIDEO_NAME_FORMAT = SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.US)

        /** 默认录制文件名：video_ + 日期时间，如 video_2026-06-03-15-49-45.mp4 */
        @JvmStatic
        fun defaultVideoFileName(): String = "video_${VIDEO_NAME_FORMAT.format(Date())}.mp4"

        @JvmStatic
        fun normalizeVideoFileName(fileName: String?): String {
            val raw = fileName?.trim().orEmpty()
            val name = if (raw.isEmpty()) defaultVideoFileName()
            else if (raw.endsWith(".mp4", true)) raw else "$raw.mp4"
            return name.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        }

        /** 可选的录制保存目录（Download、Pictures 等可写公共目录） */
        @JvmStatic
        fun getRecordDirectoryOptions(context: Context): MutableList<RecordDirOption> {
            val list = mutableListOf<RecordDirOption>()
            val seen = mutableSetOf<String>()
            val pairs = arrayOf(
                "Download" to Environment.DIRECTORY_DOWNLOADS,
                "Pictures" to Environment.DIRECTORY_PICTURES,
                "Movies" to Environment.DIRECTORY_MOVIES,
                "DCIM" to Environment.DIRECTORY_DCIM,
                "Documents" to Environment.DIRECTORY_DOCUMENTS,
            )
            for ((label, type) in pairs) {
                addRecordDir(list, seen, label, Environment.getExternalStoragePublicDirectory(type))
            }
            addRecordDir(list, seen, "Download", context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS))
            addRecordDir(list, seen, "Movies", context.getExternalFilesDir(Environment.DIRECTORY_MOVIES))
            if (list.isEmpty()) {
                addRecordDir(list, seen, "App", context.filesDir)
            }
            return list
        }

        private fun addRecordDir(
            list: MutableList<RecordDirOption>,
            seen: MutableSet<String>,
            label: String,
            dir: File?,
        ) {
            if (dir == null) return
            val key = dir.absolutePath
            if (!seen.add(key)) return
            try {
                dir.mkdirs()
                if (dir.exists() && dir.canWrite()) {
                    list.add(RecordDirOption(label, dir))
                }
            } catch (_: Throwable) {
            }
        }

        /** 在指定目录下生成录制文件的完整路径 */
        @JvmStatic
        fun buildRecordFile(directory: File?, fileName: String?): File? {
            if (directory == null) return null
            directory.mkdirs()
            if (!directory.canWrite()) return null
            return File(directory, normalizeVideoFileName(fileName))
        }

        @JvmStatic
        fun formatRecordDuration(seconds: Long): String {
            val h = seconds / 3600
            val m = (seconds % 3600) / 60
            val s = seconds % 60
            return if (h > 0) String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
            else String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    private var mUSBMonitor: USBMonitor? //USB监视器
    val assemblies: MutableList<Assembly> = CopyOnWriteArrayList()
    private val frameScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val frameWorkers = mutableMapOf<Int, AssemblyFrameWorker>()
    private val recordListeners = mutableMapOf<Int, YUVCRecordListener>()
    private val recordCallbacks = mutableMapOf<Int, AbstractUVCCameraHandler.CameraCallback>()
    private val pendingRecords = mutableMapOf<Int, PendingRecord>()
    private val pendingRecordJobs = mutableMapOf<Int, Job>()

    /** 是否录制音轨，默认 false。双 USB 摄像头场景建议保持关闭以减少编码压力。 */
    var recordAudioEnabled: Boolean = false
        set(value) {
            field = value
            assemblies.forEach { it.mHandler?.setRecordAudioEnabled(value) }
        }

    private data class PendingRecord(val outputPath: String, val listener: YUVCRecordListener?)

    /** 单路摄像头帧队列：预览线程只入队，协程里做转换与回调 */
    private inner class AssemblyFrameWorker(private val assembly: Assembly) {
        private val channel = Channel<ByteArray>(
            FRAME_QUEUE_CAPACITY,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
        private var consumerJob: Job? = null

        fun start() {
            stop()
            consumerJob = frameScope.launch {
                for (data in channel) {
                    if (!isActive) break
                    dispatchFrame(data)
                }
            }
        }

        /** 预览回调线程调用，尽快返回 */
        fun offer(nv21: ByteArray) {
            channel.trySend(nv21.copyOf())
        }

        private fun dispatchFrame(data: ByteArray) {
            assembly.yuvcListener?.result(data)
            assembly.bitmapYListener?.let { listener ->
                val bitmap = nv21ToBitmap(data, assembly.width, assembly.height)
                listener.value(bitmap)
            }
        }

        fun stop() {
            consumerJob?.cancel()
            consumerJob = null
            while (channel.tryReceive().isSuccess) { /* drain */ }
        }
    }

    private fun startFrameWorker(assembly: Assembly) {
        frameWorkers[assembly.pId]?.stop()
        frameWorkers[assembly.pId] = AssemblyFrameWorker(assembly).also { it.start() }
    }

    private fun stopFrameWorker(pId: Int) {
        frameWorkers.remove(pId)?.stop()
    }

    private fun stopAllFrameWorkers() {
        frameWorkers.values.forEach { it.stop() }
        frameWorkers.clear()
    }

    fun add(assembly: Assembly) {
        //去重复
        for (item in assemblies) {
            if (assembly.pId == item.pId) {
                item.bitmapYListener = assembly.bitmapYListener
                item.yuvcListener = assembly.yuvcListener
                return
            }
        }
        initCamera(assembly)
        assemblies.add(assembly)
    }

    fun add(pId: Int, mCameraView: UVCCameraTextureView?) {
        //去重复
        for (item in assemblies) if (pId == item.pId) return
        val assembly = Assembly()
        assembly.pId = pId
        assembly.mUVCCameraView = mCameraView
        initCamera(assembly)
        assemblies.add(assembly)
    }

    fun add(pId: Int, mCameraView: UVCCameraTextureView?, yUvcListener: YUVCListener?) {
        //去重复
        for (item in assemblies) {
            if (pId == item.pId) {
                item.yuvcListener = yUvcListener
                return
            }
        }
        val assembly = Assembly()
        assembly.pId = pId
        assembly.mUVCCameraView = mCameraView
        assembly.yuvcListener = yUvcListener
        initCamera(assembly)
        assemblies.add(assembly)
    }

    fun add(pId: Int, mCameraView: UVCCameraTextureView?, width: Int, height: Int, bitmapYListener: BitmapListener?) {
        //去重复
        for (item in assemblies) {
            if (pId == item.pId) {
                item.bitmapYListener = bitmapYListener
                return
            }
        }
        val assembly = Assembly()
        assembly.pId = pId
        assembly.mUVCCameraView = mCameraView
        assembly.bitmapYListener = bitmapYListener
        assembly.width = width
        assembly.height = height
        initCamera(assembly)
        assemblies.add(assembly)
    }

    //4秒后检查摄像头，没启动成功就重启
    @JvmOverloads
    fun autoRestart(millisecond: Int = 4000) {
        CoroutineScope(Dispatchers.IO).launch {
            delay(millisecond.toLong())
            for (item in assemblies) {
                if (!item.runSuccess) reStart(item.pId)
                delay(millisecond.toLong())
            }
        }
    }

    fun setListener(pId: Int, yUvcListener: YUVCListener?) {
        for (item in assemblies) {
            if (pId == item.pId) item.yuvcListener = yUvcListener
        }
    }

    fun isRecording(pId: Int): Boolean {
        val assembly = findAssembly(pId) ?: return false
        return assembly.mHandler?.isRecording == true
    }

    fun hasPendingRecording(pId: Int): Boolean = pendingRecords.containsKey(pId)

    /**
     * 开始录制到指定文件路径
     * @return true 已开始录制；false 摄像头尚未就绪，已排队等待连接后自动开始
     */
    @JvmOverloads
    fun startRecording(pId: Int, outputPath: String, listener: YUVCRecordListener? = null): Boolean {
        val assembly = findAssembly(pId) ?: return false
        val handler = assembly.mHandler ?: return false
        if (handler.isRecording) return true
        if (!handler.isOpened) {
            pendingRecords[pId] = PendingRecord(outputPath, listener)
            watchPendingRecording(pId)
            return false
        }
        startRecordingNow(pId, outputPath, listener)
        return true
    }

    private fun startRecordingNow(pId: Int, outputPath: String, listener: YUVCRecordListener?) {
        val handler = findAssembly(pId)?.mHandler ?: return
        if (handler.isRecording) return
        handler.setRecordAudioEnabled(recordAudioEnabled)
        listener?.let { recordListeners[pId] = it }
        val callback = object : AbstractUVCCameraHandler.CameraCallback {
            override fun onOpen() {}
            override fun onClose() {}
            override fun onStartPreview() {}
            override fun onStopPreview() {}
            override fun onStartRecording() {
                activity?.runOnUiThread { recordListeners[pId]?.onStartRecording() }
            }
            override fun onStopRecording() {
                activity?.runOnUiThread {
                    recordListeners[pId]?.onStopRecording(outputPath)
                    clearRecordCallback(pId)
                }
            }
            override fun onError(e: Exception) {
                activity?.runOnUiThread {
                    recordListeners[pId]?.onError(e)
                    clearRecordCallback(pId)
                }
            }
        }
        recordCallbacks[pId]?.let { handler.removeCallback(it) }
        recordCallbacks[pId] = callback
        handler.addCallback(callback)
        handler.startRecording(outputPath)
    }

    private fun watchPendingRecording(pId: Int) {
        pendingRecordJobs[pId]?.cancel()
        pendingRecordJobs[pId] = frameScope.launch {
            repeat(40) {
                delay(500)
                if (!isActive) return@launch
                if (tryStartPendingRecording(pId)) return@launch
            }
            val pending = pendingRecords.remove(pId) ?: return@launch
            pendingRecordJobs.remove(pId)
            activity?.runOnUiThread {
                pending.listener?.onError(IllegalStateException("摄像头连接超时"))
            }
        }
    }

    private fun tryStartPendingRecording(pId: Int): Boolean {
        val pending = pendingRecords[pId] ?: return false
        val handler = findAssembly(pId)?.mHandler ?: return false
        if (!handler.isOpened) return false
        pendingRecords.remove(pId)
        pendingRecordJobs.remove(pId)?.cancel()
        activity?.runOnUiThread { startRecordingNow(pId, pending.outputPath, pending.listener) }
        return true
    }

    private fun cancelPendingRecording(pId: Int) {
        pendingRecords.remove(pId)
        pendingRecordJobs.remove(pId)?.cancel()
    }

    /** 结束录制（含取消等待中的录制） */
    fun stopRecording(pId: Int) {
        cancelPendingRecording(pId)
        findAssembly(pId)?.mHandler?.stopRecording()
    }

    private fun findAssembly(pId: Int): Assembly? {
        for (item in assemblies) if (pId == item.pId) return item
        return null
    }

    private fun clearRecordCallback(pId: Int) {
        val assembly = findAssembly(pId)
        recordCallbacks.remove(pId)?.let { assembly?.mHandler?.removeCallback(it) }
        recordListeners.remove(pId)
    }

    private fun stopAllRecording() {
        pendingRecords.keys.toList().forEach { cancelPendingRecording(it) }
        for (item in assemblies) {
            if (item.mHandler?.isRecording == true) item.mHandler?.stopRecording()
        }
    }

    fun setListener(pId: Int, width: Int, height: Int, bitmapYListener: BitmapListener?) {
        for (item in assemblies) {
            if (pId == item.pId) {
                item.bitmapYListener = bitmapYListener
                item.width = width
                item.height = height
            }
        }
    }

    //关闭并移除摄像头
    fun remove(pId: Int) {
        stopRecording(pId)
        clearRecordCallback(pId)
        stopFrameWorker(pId)
        for (item in assemblies) {
            if (pId == item.pId) {
                if (item.mHandler != null) {
                    item.mHandler!!.close()
                    item.mHandler!!.release()
                    item.mHandler = null
                }
            }
        }
        var obj: Assembly? = null
        for (item in assemblies) if (pId == item.pId) obj = item
        assemblies.remove(obj)
    }

    //关闭并移除全部摄像头
    fun removeAll() {
        stopAllRecording()
        stopAllFrameWorkers()
        for (item in assemblies) {
            if (item.mHandler != null) {
                item.mHandler!!.close()
                item.mHandler!!.release()
                item.mHandler = null
            }
        }
        assemblies.clear()
    }

    val usbDevice: MutableList<UsbDevice?>
        get() = if (mUSBMonitor != null) getUsbDevice(mUSBMonitor!!) else mutableListOf()

    //获取摄像头列表
    fun getUsbDevice(mUSBMonitor: USBMonitor): MutableList<UsbDevice?> {
        val filter = DeviceFilter(-1, -1, 239, 2, -1, null, null, null, false)
        return mUSBMonitor.getDeviceList(filter)
    }

    private fun initCamera(assembly: Assembly) {
        if (assembly.mHandler != null) {
            assembly.mHandler!!.close()
            assembly.mHandler!!.release()
            assembly.mHandler = null
        }
        assembly.mUVCCameraView.aspectRatio = (assembly.width / assembly.height.toFloat()).toDouble()
        assembly.mHandler = UVCCameraHandler.createHandler(activity, assembly.mUVCCameraView, 1, assembly.width, assembly.height, UVCCamera.FRAME_FORMAT_MJPEG, 0.5f) { frame: ByteBuffer? ->
            val inputBuffer = ByteBuffer.allocate(frame!!.capacity())
            inputBuffer.clear()
            frame.position(inputBuffer.remaining())
            frame.flip()
            inputBuffer.put(frame)
            if (inputBuffer.hasArray()) {
                assembly.runSuccess = true
                if (assembly.yuvcListener != null || assembly.bitmapYListener != null) {
                    frameWorkers[assembly.pId]?.offer(inputBuffer.array())
                }
            }
        }
        assembly.mHandler?.setRecordAudioEnabled(recordAudioEnabled)
        startFrameWorker(assembly)
    }

    fun reStart(pId: Int) {
        try {
            var item: Assembly? = null
            for (obj in assemblies) if (pId == obj.pId) item = obj
            if (item == null) return
            onStop(pId)
            mUSBMonitor!!.unregister()
            mUSBMonitor!!.register()
            if (item.mUVCCameraView != null && item.isOnPause) {
                item.mUVCCameraView.onResume()
                item.isOnPause = false
            }
        } catch (t: Throwable) {
            Log.e(TAG, "重启摄像头失败" + t.message)
        }
    }

    fun onStart() {
        try {
            for (obj in assemblies){
                onStop(obj.pId)
            }
            if (mUSBMonitor != null) {
                mUSBMonitor!!.unregister()
                mUSBMonitor!!.register()
            }
            for (item in assemblies) {
                if (item.mUVCCameraView != null && item.isOnPause) {
                    item.mUVCCameraView.onResume()
                    item.isOnPause = false
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "打开摄像头失败" + t.message)
        }
    }

    fun onStop(pId: Int) {
        try {
            stopRecording(pId)
            for (obj in assemblies) {
                if (pId == obj.pId) {
                    obj.mHandler.close()
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "停止摄像头失败" + t.message)
        }
    }

    fun onStop() {
        try {
            stopAllRecording()
            for (item in assemblies) {
                if (item.mHandler != null) item.mHandler.close()

                if (item.mUVCCameraView != null && !item.isOnPause) {
                    item.mUVCCameraView.onPause()
                    item.isOnPause = true
                }
            }
            if (mUSBMonitor != null) mUSBMonitor!!.unregister()
        } catch (t: Throwable) {
            Log.e(TAG, "停止摄像头失败" + t.message)
        }
    }

    fun onDestroy() {
        try {
            stopAllRecording()
            stopAllFrameWorkers()
            frameScope.cancel()
            for (item in assemblies) {
                if (item.mHandler != null) {
                    item.mHandler!!.close()
                    item.mHandler!!.release()
                    item.mHandler = null
                }
                if (item.mUVCCameraView != null) item.mUVCCameraView = null
            }
            assemblies.clear()
            if (mUSBMonitor != null) {
                mUSBMonitor!!.destroy()
                mUSBMonitor = null
            }
        } catch (t: Throwable) {
            Log.e(TAG, "注销摄像头失败" + t.message)
        }
    }

    private val mOnDeviceConnectListener: USBMonitor.OnDeviceConnectListener = object : USBMonitor.OnDeviceConnectListener {
        override fun onAttach(device: UsbDevice) {
            if (showLog) Log.v(TAG, "设备onAttach:$device")
            //连接上了device，就用requestPermission去初始化。然后会进入onConnect方法
            var isFound = false
            for (item in assemblies) {
                if (device.productId == item.pId) isFound = true
            }
            if (isFound) mUSBMonitor!!.requestPermission(device)
        }

        override fun onConnect(device: UsbDevice, ctrlBlock: USBMonitor.UsbControlBlock?, createNew: Boolean) {
            if (showLog) Log.v(TAG, "\"■■■■■■■■■■■■■■■■设备onConnect:$device")
            for (item in assemblies) {
                if (device.productId == item.pId) {
                    try {
                        if (item.mHandler == null || item.mHandler.isReleased) {
                            initCamera(item)
                        }
                        if (!item.mHandler.isOpened) {
                            item.mHandler.open(ctrlBlock)
                            val st = item.mUVCCameraView.surfaceTexture
                            if (st != null) item.mHandler.startPreview(Surface(st))
                        }
                        tryStartPendingRecording(item.pId)
                    } catch (t: Throwable) {
                        Log.e(TAG, "打开摄像头失败" + t.message)
                    }
                }
            }
        }

        override fun onDisconnect(device: UsbDevice, ctrlBlock: USBMonitor.UsbControlBlock?) {
            if (showLog) Log.v(TAG, "设备onDisconnect:$device")
            for (item in assemblies) {
                if (device.productId == item.pId) {
                    if (item.mHandler == null) {
                        Log.e(TAG, "close.■■■■■■■■■■■■■■■■■■■■■■■mHandlerR=null■■■■■■■■■■■■■■■■■■■■■■■■■■■")
                        return
                    }
                    try {
                        item.mHandler.close()
                    } catch (t: Throwable) {
                        Log.e(TAG, "断开摄像头失败" + t.message)
                    }
                }
            }
        }

        override fun onDettach(device: UsbDevice?) {
            if (showLog) Log.v(TAG, "摄像头已断开:$device")
            Toast.makeText(activity, "摄像头已断开", Toast.LENGTH_SHORT).show()
        }

        override fun onCancel(device: UsbDevice?) {
            if (showLog) Log.v(TAG, "设备onCancel:$device")
        }
    }

    init {
        mUSBMonitor = USBMonitor(activity, mOnDeviceConnectListener)
    }
}
