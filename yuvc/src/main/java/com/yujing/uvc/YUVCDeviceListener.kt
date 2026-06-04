package com.yujing.uvc

import android.hardware.usb.UsbDevice

/** USB 设备连接与权限回调（可选） */
interface YUVCDeviceListener {
    fun onAttach(device: UsbDevice)
    fun onConnect(device: UsbDevice)
    fun onDisconnect(device: UsbDevice)
    fun onDetach(device: UsbDevice)
    fun onCancel(device: UsbDevice)
}
