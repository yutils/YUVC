package com.yujing.uvc

import android.hardware.usb.UsbDevice

/**
 * USB 摄像头唯一标识。
 */
class CameraKey @JvmOverloads constructor(
    @JvmField val vendorId: Int,
    @JvmField val productId: Int,
) {
    fun matches(device: UsbDevice?): Boolean {
        if (device == null) return false
        return device.vendorId == vendorId && device.productId == productId
    }

    fun matches(assembly: Assembly?): Boolean {
        if (assembly == null) return false
        return assembly.vendorId == vendorId && assembly.pId == productId
    }

    override fun toString(): String =
        if (vendorId < 0) "pid:$productId" else "vid:$vendorId,pid:$productId"
}
