package com.yujing.yuvc

import android.hardware.usb.UsbDevice
import com.yujing.uvc.CameraKey
import com.yujing.uvc.CameraKey.Companion.from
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
            .mapIndexed { index, device -> CameraSlot(device, from(device), index) }
    }

    fun firstDevice(list: MutableList<out UsbDevice?>?): UsbDevice? {
        if (list == null) return null
        for (d in list) {
            if (d != null) return d
        }
        return null
    }

    fun keyFrom(device: UsbDevice?): CameraKey? {
        return if (device == null) null else from(device)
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
}
