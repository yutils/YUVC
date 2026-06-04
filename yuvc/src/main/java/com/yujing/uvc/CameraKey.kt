package com.yujing.uvc

import android.hardware.usb.UsbDevice
import com.yujing.uvc.CameraKey.Companion.legacy

/**
 * USB 摄像头唯一标识。默认 [legacy] 仅按 productId 匹配，与旧版行为一致。
 */
class CameraKey @JvmOverloads constructor(
    /** vendorId < 0 时只比较 productId */
    @JvmField val vendorId: Int,
    @JvmField val productId: Int,
) {
    fun matches(device: UsbDevice?): Boolean {
        if (device == null) return false
        if (vendorId < 0) return device.productId == productId
        return device.vendorId == vendorId && device.productId == productId
    }

    fun matches(assembly: Assembly?): Boolean {
        if (assembly == null) return false
        if (vendorId < 0 && assembly.vendorId < 0) return assembly.pId == productId
        if (vendorId < 0) return assembly.pId == productId
        return assembly.vendorId == vendorId && assembly.pId == productId
    }

    override fun toString(): String =
        if (vendorId < 0) "pid:$productId" else "vid:$vendorId,pid:$productId"

    companion object {
        @JvmStatic
        fun from(device: UsbDevice): CameraKey =
            CameraKey(device.vendorId, device.productId)

        /** 与历史用法一致：仅 productId */
        @JvmStatic
        fun legacy(productId: Int): CameraKey = CameraKey(-1, productId)
    }
}
