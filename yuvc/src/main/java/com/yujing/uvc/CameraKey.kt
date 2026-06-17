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

    companion object {
        @JvmStatic
        fun from(device: android.hardware.usb.UsbDevice): CameraKey =
            CameraKey(device.vendorId, device.productId)

        /** @deprecated 仅 productId 匹配已废弃，请使用完整 CameraKey(vendorId, productId) */
        @JvmStatic
        @Deprecated("使用完整 CameraKey(vendorId, productId)", ReplaceWith("CameraKey(vendorId, productId)"))
        fun legacy(productId: Int): CameraKey = CameraKey(-1, productId)
    }
}
