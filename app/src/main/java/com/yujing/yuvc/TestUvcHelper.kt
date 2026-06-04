package com.yujing.yuvc

import android.hardware.usb.UsbDevice
import com.yujing.uvc.CameraKey
import com.yujing.uvc.CameraKey.Companion.from

/** 测试页共用：取首个 UVC 设备与 CameraKey  */
internal object TestUvcHelper {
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
        return ("VID=" + device.getVendorId() + " PID=" + device.getProductId()
                + "\n" + device.getDeviceName())
    }
}