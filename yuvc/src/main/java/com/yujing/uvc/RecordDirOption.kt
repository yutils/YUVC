package com.yujing.uvc

import java.io.File

/** 录制保存目录选项 */
class RecordDirOption(
     val label: String,
     val directory: File,
) {

    override fun toString(): String = label
}
