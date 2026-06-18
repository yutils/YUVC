package com.yujing.yuvc.utils

import android.app.Activity
import android.view.LayoutInflater
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.yujing.uvc.RecordDirOption
import com.yujing.uvc.SegmentedRecordSession
import com.yujing.uvc.YUVC
import com.yujing.yuvc.R

/**
 * 录制弹窗：目录选择 + 文件名 + 分段时长。
 * UsbCameraActivity 和 MainActivityAutoTwo 统一调用。
 */
object RecordDialogHelper {

    data class Result(
        val directory: RecordDirOption,
        val fileName: String,
        val segmentMinutes: Int,
        val recordAudio: Boolean,
    )

    /**
     * 弹出录制设置弹窗。用户点击「开始」后通过 [onConfirmed] 回调返回选择结果。
     * 用户取消时不会回调。
     */
    fun show(
        activity: Activity,
        defaultFileName: String = YUVC.defaultVideoFileName(),
        onConfirmed: (Result) -> Unit,
    ): AlertDialog {
        val dirs = YUVC.getRecordDirectoryOptions(activity)
        if (dirs.isEmpty()) {
            Toast.makeText(activity, "没有可写的保存目录", Toast.LENGTH_SHORT).show()
            return AlertDialog.Builder(activity).create()
        }
        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_record_save, null, false)
        val spDir = view.findViewById<Spinner>(R.id.sp_dir)
        val etName = view.findViewById<EditText>(R.id.et_file_name)
        val spSegment = view.findViewById<Spinner>(R.id.sp_segment_minutes)
        val rgAudio = view.findViewById<RadioGroup>(R.id.rg_audio)

        val labels = dirs.map { it.label }.toTypedArray()
        spDir.adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, labels)
        spDir.setSelection(0)
        etName.setText(defaultFileName)
        SegmentedRecordSession.bindSegmentMinuteSpinner(spSegment, activity)

        val dialog = AlertDialog.Builder(activity)
            .setView(view)
            .setCancelable(true)
            .create()
        if (dialog.window != null) {
            dialog.window!!.setBackgroundDrawableResource(android.R.color.transparent)
        }
        view.findViewById<View>(R.id.bt_cancel).setOnClickListener { dialog.dismiss() }
        view.findViewById<View>(R.id.bt_start).setOnClickListener {
            val dirOpt = dirs.getOrNull(spDir.selectedItemPosition) ?: dirs[0]
            val fileName = etName.text.toString()
            val segmentMinutes = SegmentedRecordSession.readSegmentMinutes(spSegment)
            val recordAudio = rgAudio.checkedRadioButtonId == R.id.rb_record_audio
            dialog.dismiss()
            onConfirmed(Result(dirOpt, fileName, segmentMinutes, recordAudio))
        }
        dialog.show()
        return dialog
    }
}
