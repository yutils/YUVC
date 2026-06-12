package com.yujing.yuvc.utils

import android.app.Activity
import android.hardware.usb.UsbDevice
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.serenegiant.usb.Size
import com.yujing.uvc.CameraKey
import com.yujing.uvc.YUVC

/** 测试页共用：设备列表、CameraKey、文案 */
object TestUvcHelper {

    data class CameraSlot(
        val device: UsbDevice,
        val key: CameraKey,
        val index: Int,
    )

    fun listSlots(yuvc: YUVC): List<CameraSlot> {
        return yuvc.usbDevice
            .filterNotNull()
            .sortedWith(compareBy({ it.deviceName }, { it.deviceId }))
            .mapIndexed { index, device -> CameraSlot(device, CameraKey(device.vendorId, device.productId), index) }
    }

    /**
     * 按物理设备定位槽位。同型号多摄像头时不能仅用 [CameraKey]（VID/PID 相同），
     * 须优先 [UsbDevice.getDeviceId] / [UsbDevice.getDeviceName]。
     */
    fun findSlotForDevice(slots: List<CameraSlot>, device: UsbDevice): CameraSlot? {
        slots.find { it.device.deviceId == device.deviceId }?.let { return it }
        slots.find { it.device.deviceName == device.deviceName }?.let { return it }
        val sameKey = slots.filter { it.key.matches(device) }
        if (sameKey.size == 1) return sameKey.first()
        return null
    }

    fun firstDevice(list: MutableList<out UsbDevice?>?): UsbDevice? {
        if (list == null) return null
        for (d in list) {
            if (d != null) return d
        }
        return null
    }

    fun keyFrom(device: UsbDevice?): CameraKey? {
        return if (device == null) null else CameraKey(device.vendorId, device.productId)
    }

    fun deviceInfo(device: UsbDevice?): String {
        if (device == null) return "无设备"
        return "VID=${device.vendorId} PID=${device.productId}\n${device.deviceName}"
    }

    fun slotLabel(slot: CameraSlot, total: Int): String {
        return "当前：${slot.index + 1}/$total  VID=${slot.key.vendorId}  PID=${slot.key.productId}"
    }

    fun switchButtonLabel(currentIndex: Int, total: Int): String {
        return if (total <= 1) "切换摄像头 (仅1个)"
        else "切换摄像头 (${currentIndex + 1}/$total)"
    }

    /**
     * 弹出当前摄像头可用分辨率列表对话框（按面积从小到大排序），用户选择后通过 [onPicked] 回调。
     * 摄像头未连接或没有可用分辨率时提示并返回。
     */
    fun pickResolution(
        activity: Activity,
        yuvc: YUVC,
        key: CameraKey,
        onPicked: (Size) -> Unit,
    ) {
        val raw = yuvc.getSupportedSizeList(key)
        if (raw == null || raw.isEmpty()) {
            Toast.makeText(activity, "请先连接摄像头或该设备无可用分辨率", Toast.LENGTH_LONG).show()
            return
        }
        val sizes = raw
            .distinctBy { it.width to it.height }
            .sortedWith(compareBy({ it.width.toLong() * it.height }, { it.width }, { it.height }))
        val current = yuvc.getPreviewSize(key)
        val labels = sizes.map { size ->
            val mark = if (current != null && current[0] == size.width && current[1] == size.height) " ✓ 当前" else ""
            "${size.width}×${size.height}$mark"
        }.toTypedArray()
        AlertDialog.Builder(activity)
            .setTitle("选择分辨率（${sizes.size} 项）")
            .setItems(labels) { _, which -> onPicked(sizes[which]) }
            .setNegativeButton("取消", null)
            .show()
    }
}
