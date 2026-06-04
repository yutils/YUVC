package com.yujing.uvc

import android.hardware.usb.UsbDevice

/** [YUVCDeviceListener] 空实现 */
open class YUVCDeviceListenerAdapter : YUVCDeviceListener {
    override fun onAttach(device: UsbDevice) {}
    override fun onConnect(device: UsbDevice) {}
    override fun onDisconnect(device: UsbDevice) {}
    override fun onDetach(device: UsbDevice) {}
    override fun onCancel(device: UsbDevice) {}
}
