package com.yujing.uvc

import android.content.Context
import android.os.Handler
import android.os.SystemClock
import android.widget.ArrayAdapter
import android.widget.Spinner
import java.io.File

/**
 * 按固定时长自动切段保存 MP4（文件名 _01、_02… 递增）。
 * 每段独立文件，避免长时间单文件过大导致卡顿。
 *
 * 计时策略：从原始录制起点（[recordingStartMs]）计算绝对段边界，
 * 消除段间 settle 延迟累积漂移。
 */
class SegmentedRecordSession private constructor(
    private val handler: Handler,
    private val yuvc: YUVC,
    private val key: CameraKey,
    private val directory: File,
    private val baseFileName: String,
    private val segmentMinutes: Int,
    private val listener: SegmentedRecordListener,
) {
    private val segmentDurationMs = segmentMinutes.coerceIn(1, 60) * 60_000L
    private val savedSegments = mutableListOf<String>()
    private var active = false
    private var rotating = false
    private var startedNotified = false
    private var segmentIndex = 1

    /** 原始录制起点（首次 onStartRecording 时设定，不再重置） */
    private var recordingStartMs = 0L
    private var currentPath: String? = null
    private var segmentRetryCount = 0

    /**
     * 精确调度下一次段边界检查。
     * 从原始起点计算当前段还剩多久到期，用 postDelayed 精确触发，
     * 避免轮询导致的累积漂移。
     */
    private fun scheduleNextCheck() {
        handler.removeCallbacks(segmentCheck)
        if (!active || recordingStartMs <= 0L) return
        val now = SystemClock.elapsedRealtime()
        val totalElapsed = now - recordingStartMs
        val nextBoundary = segmentIndex * segmentDurationMs
        val remaining = nextBoundary - totalElapsed
        if (remaining <= 0) {
            // 已经跨过边界，立即触发
            segmentCheck.run()
        } else {
            handler.postDelayed(segmentCheck, remaining)
        }
    }

    private val segmentCheck = object : Runnable {
        override fun run() {
            if (!active || recordingStartMs <= 0L) return
            val totalElapsed = SystemClock.elapsedRealtime() - recordingStartMs
            if (totalElapsed >= segmentIndex * segmentDurationMs) {
                rotating = true
                yuvc.stopRecording(key)
            } else {
                scheduleNextCheck()
            }
        }
    }

    private val recordListener = object : YUVCRecordListener {
        override fun onStartRecording() {
            if (recordingStartMs <= 0L) {
                // 首段：记录原始起点
                recordingStartMs = SystemClock.elapsedRealtime()
            }
            if (!startedNotified) {
                startedNotified = true
                listener.onRecordingStarted()
            }
            currentPath?.let { listener.onSegmentStarted(segmentIndex, it) }
            scheduleNextCheck()
        }

        override fun onStopRecording(outputPath: String) {
            handler.removeCallbacks(segmentCheck)
            val file = File(outputPath)
            val tooSmall = file.length() < MIN_VALID_SEGMENT_BYTES
            if (tooSmall && active && rotating && segmentRetryCount < MAX_SEGMENT_RETRY) {
                segmentRetryCount++
                file.delete()
                rotating = false
                handler.postDelayed({ startCurrentSegment(firstSegment = false) }, SEGMENT_RETRY_GAP_MS)
                return
            }
            segmentRetryCount = 0
            if (!tooSmall) {
                savedSegments.add(outputPath)
                listener.onSegmentSaved(segmentIndex, outputPath)
            } else if (active) {
                active = false
                listener.onError(IllegalStateException("分段 $segmentIndex 无有效视频数据，预览可能已中断"))
                yuvc.endSegmentRecording(key)
                return
            }
            if (!active) {
                yuvc.endSegmentRecording(key)
                finishStopped()
                return
            }
            if (rotating) {
                rotating = false
                segmentIndex++
                startCurrentSegment(firstSegment = false)
            }
        }

        override fun onError(e: Exception) {
            active = false
            rotating = false
            handler.removeCallbacks(segmentCheck)
            yuvc.endSegmentRecording(key)
            listener.onError(e)
        }
    }

    fun stop() {
        if (!active) return
        active = false
        rotating = false
        handler.removeCallbacks(segmentCheck)
        yuvc.stopRecording(key)
    }

    fun isActive(): Boolean = active

    fun currentSegmentIndex(): Int = segmentIndex

    private fun startCurrentSegment(firstSegment: Boolean) {
        if (!active) return
        val file = YUVC.buildSegmentedRecordFile(directory, baseFileName, segmentIndex)
            ?: run {
                active = false
                yuvc.endSegmentRecording(key)
                listener.onError(IllegalStateException("无法创建分段文件"))
                return
            }
        currentPath = file.absolutePath
        yuvc.startRecordingSegment(
            key,
            file.absolutePath,
            recordListener,
            awaitSettle = !firstSegment,
        )
    }

    private fun finishStopped() {
        active = false
        listener.onRecordingStopped(savedSegments.toList())
    }

    companion object {
        private const val SEGMENT_RETRY_GAP_MS = 2000L
        private const val MIN_VALID_SEGMENT_BYTES = 8 * 1024L
        private const val MAX_SEGMENT_RETRY = 2

        @JvmStatic
        @JvmOverloads
        fun start(
            handler: Handler,
            yuvc: YUVC,
            vId: Int,
            pId: Int,
            directory: File,
            baseFileName: String,
            segmentMinutes: Int,
            listener: SegmentedRecordListener,
        ): SegmentedRecordSession = start(
            handler, yuvc, CameraKey(vId, pId), directory, baseFileName, segmentMinutes, listener,
        )

        @JvmStatic
        @JvmOverloads
        fun start(
            handler: Handler,
            yuvc: YUVC,
            key: CameraKey,
            directory: File,
            baseFileName: String,
            segmentMinutes: Int,
            listener: SegmentedRecordListener,
        ): SegmentedRecordSession {
            val session = SegmentedRecordSession(
                handler, yuvc, key, directory, baseFileName, segmentMinutes, listener,
            )
            session.active = true
            yuvc.beginSegmentRecording(key)
            session.startCurrentSegment(firstSegment = true)
            return session
        }

        @JvmStatic
        fun bindSegmentMinuteSpinner(spinner: Spinner, context: Context) {
            val labels = Array(60) { i -> "${i + 1} 分钟" }
            spinner.adapter = ArrayAdapter(
                context, android.R.layout.simple_spinner_dropdown_item, labels,
            )
            spinner.setSelection(4) // 默认5分钟
        }

        @JvmStatic
        fun readSegmentMinutes(spinner: Spinner): Int = spinner.selectedItemPosition + 1
    }
}
