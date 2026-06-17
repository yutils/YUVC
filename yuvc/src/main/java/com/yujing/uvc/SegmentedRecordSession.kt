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
    private var segmentStartMs = 0L
    private var currentPath: String? = null
    private var segmentRetryCount = 0

    private val segmentCheck = object : Runnable {
        override fun run() {
            if (!active) return
            if (segmentStartMs <= 0L) {
                handler.postDelayed(this, SEGMENT_POLL_MS)
                return
            }
            val elapsed = SystemClock.elapsedRealtime() - segmentStartMs
            if (elapsed >= segmentDurationMs) {
                rotating = true
                yuvc.stopRecording(key)
            } else {
                handler.postDelayed(this, SEGMENT_POLL_MS)
            }
        }
    }

    private val recordListener = object : YUVCRecordListener {
        override fun onStartRecording() {
            segmentStartMs = SystemClock.elapsedRealtime()
            if (!startedNotified) {
                startedNotified = true
                listener.onRecordingStarted()
            }
            currentPath?.let { listener.onSegmentStarted(segmentIndex, it) }
            handler.removeCallbacks(segmentCheck)
            handler.postDelayed(segmentCheck, SEGMENT_POLL_MS)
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
        private const val SEGMENT_POLL_MS = 500L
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
            spinner.setSelection(0)
        }

        @JvmStatic
        fun readSegmentMinutes(spinner: Spinner): Int = spinner.selectedItemPosition + 1
    }
}
