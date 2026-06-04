package com.yujing.uvc

/** NV21 帧回调 */
fun interface YUVCListener {
    fun result(data: ByteArray)
}
