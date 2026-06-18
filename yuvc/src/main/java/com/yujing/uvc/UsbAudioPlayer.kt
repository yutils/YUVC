package com.yujing.uvc

import android.Manifest
import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.os.Process
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresPermission

/**
 * USB 摄像头音频实时播放器。
 *
 * 当 USB 摄像头带有麦克风（UAC 设备）时，通过 AudioRecord 采集音频并通过 AudioTrack 播放到扬声器。
 * Android 会自动将 AudioRecord 路由到已连接的 USB 音频输入设备。
 */
class UsbAudioPlayer {

    companion object {
        private const val TAG = "UsbAudioPlayer"
        private const val SAMPLE_RATE = 44100
        private const val CHANNEL_IN = AudioFormat.CHANNEL_IN_MONO
        private const val CHANNEL_OUT = AudioFormat.CHANNEL_OUT_MONO
        private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
        private const val READ_BUFFER_SIZE = 1024
    }

    @Volatile
    var isPlaying = false
        private set

    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var captureThread: Thread? = null

    /**
     * 检测 USB 设备是否包含音频接口（UAC）。
     */
    fun hasUsbAudio(usbDevice: UsbDevice): Boolean {
        return (0 until usbDevice.interfaceCount).any {
            usbDevice.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_AUDIO
        }
    }

    /**
     * 启动音频采集和播放。
     * 会自动尝试将 AudioRecord 绑定到 USB 音频输入设备。
     */
    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    @RequiresApi(Build.VERSION_CODES.M)
    fun start(context: Context) {
        if (isPlaying) return

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        // 创建 AudioRecord
        val minBufSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_IN, ENCODING)
        val recordBufSize = maxOf(minBufSize, READ_BUFFER_SIZE * 4)
        audioRecord = AudioRecord(
            MediaRecorder.AudioSource.DEFAULT,
            SAMPLE_RATE, CHANNEL_IN, ENCODING, recordBufSize
        )

        // 尝试绑定到 USB 音频输入设备
        val usbInputDevice = findUsbAudioInputDevice(audioManager)
        if (usbInputDevice != null) {
            val ok = audioRecord?.setPreferredDevice(usbInputDevice) ?: false
            Log.i(TAG, "绑定 USB 音频输入设备: $ok, 设备名: ${usbInputDevice.productName}")
        } else {
            Log.i(TAG, "未找到 USB 音频输入设备，使用默认音频源")
        }

        // 创建 AudioTrack 用于播放
        val outMinBufSize = AudioTrack.getMinBufferSize(SAMPLE_RATE, CHANNEL_OUT, ENCODING)
        val trackBufSize = maxOf(outMinBufSize, READ_BUFFER_SIZE * 4)
        audioTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(CHANNEL_OUT)
                    .setEncoding(ENCODING)
                    .build()
            )
            .setBufferSizeInBytes(trackBufSize)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        // 验证初始化
        if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
            Log.e(TAG, "AudioRecord 初始化失败")
            release()
            return
        }
        if (audioTrack?.state != AudioTrack.STATE_INITIALIZED) {
            Log.e(TAG, "AudioTrack 初始化失败")
            release()
            return
        }

        isPlaying = true
        audioRecord?.startRecording()
        audioTrack?.play()
        Log.i(TAG, "开始音频采集和播放")

        captureThread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val buffer = ByteArray(READ_BUFFER_SIZE)
            while (isPlaying) {
                val readBytes = audioRecord?.read(buffer, 0, buffer.size) ?: -1
                if (readBytes > 0) {
                    audioTrack?.write(buffer, 0, readBytes)
                } else if (readBytes < 0) {
                    Log.e(TAG, "AudioRecord read 错误: $readBytes")
                    break
                }
            }
        }, "UsbAudioCapture").also {
            it.isDaemon = true
            it.start()
        }
    }

    /**
     * 停止音频采集和播放，释放所有资源。
     */
    fun stop() {
        if (!isPlaying && audioRecord == null && audioTrack == null) return
        isPlaying = false
        captureThread?.join(500)
        captureThread = null
        release()
        Log.i(TAG, "音频采集和播放已停止")
    }

    private fun release() {
        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }
        audioRecord?.release()
        audioRecord = null
        try {
            audioTrack?.stop()
        } catch (_: Exception) {
        }
        audioTrack?.release()
        audioTrack = null
    }

    @RequiresApi(Build.VERSION_CODES.M)
    private fun findUsbAudioInputDevice(audioManager: AudioManager): AudioDeviceInfo? {
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
        return devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
        }
    }
}
