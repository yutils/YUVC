package com.yujing.uvc

import android.content.Context
import android.graphics.Bitmap
import android.renderscript.Allocation
import android.renderscript.Element
import android.renderscript.RenderScript
import android.renderscript.ScriptIntrinsicYuvToRGB
import android.renderscript.Type
import androidx.core.graphics.createBitmap

object Utils {

    /**
     * 高效
     * @param nv21 图片
     * @param width 宽
     * @param height 高
     * @param context context
     * @return Bitmap
     */
    @JvmStatic
    @Deprecated("请使用 nv21ToBitmap(nv21: ByteArray, width: Int, height: Int)")
    fun nv21ToBitmap(nv21: ByteArray, width: Int, height: Int, context: Context?): Bitmap {
        val rs = RenderScript.create(context)
        val toRgb = ScriptIntrinsicYuvToRGB.create(rs, Element.U8_4(rs))
        val yuvType = (Type.Builder(rs, Element.U8(rs))).setX(nv21.size)
        val `in` = Allocation.createTyped(rs, yuvType.create(), 1)
        val rgbaType = (Type.Builder(rs, Element.RGBA_8888(rs))).setX(width).setY(height)
        val out = Allocation.createTyped(rs, rgbaType.create(), 1)

        `in`.copyFrom(nv21)
        toRgb.setInput(`in`)
        toRgb.forEach(out)
        val newBitmap = createBitmap(width, height)
        out.copyTo(newBitmap)

        out.destroy()
        `in`.destroy()
        toRgb.destroy()
        rs.destroy()
        return newBitmap
    }

    // NV21 转 Bitmap（优化版，适配 YUV_420_888 的逻辑）
    @JvmStatic
    fun nv21ToBitmap(nv21: ByteArray, width: Int, height: Int): Bitmap {
        val argb = IntArray(width * height)
        for (y in 0 until height step 2) {
            for (x in 0 until width step 2) {
                val yIndex = y * width + x
                val uvIndex = width * height + (y / 2) * width + (x / 2) * 2

                val y0 = (nv21[yIndex].toInt() and 0xFF) - 16
                val y1 = (nv21[yIndex + 1].toInt() and 0xFF) - 16
                val y2 = (nv21[(y + 1) * width + x].toInt() and 0xFF) - 16
                val y3 = (nv21[(y + 1) * width + x + 1].toInt() and 0xFF) - 16
                val v = (nv21[uvIndex].toInt() and 0xFF) - 128
                val u = (nv21[uvIndex + 1].toInt() and 0xFF) - 128

                val y0Term = 298 * y0
                val y1Term = 298 * y1
                val y2Term = 298 * y2
                val y3Term = 298 * y3
                val uTerm = -100 * u - 208 * v
                val vTerm = 408 * v
                val uBlue = 516 * u

                val r0 = ((y0Term + vTerm) shr 8).coerceIn(0, 255)
                val g0 = ((y0Term + uTerm) shr 8).coerceIn(0, 255)
                val b0 = ((y0Term + uBlue) shr 8).coerceIn(0, 255)
                val r1 = ((y1Term + vTerm) shr 8).coerceIn(0, 255)
                val g1 = ((y1Term + uTerm) shr 8).coerceIn(0, 255)
                val b1 = ((y1Term + uBlue) shr 8).coerceIn(0, 255)
                val r2 = ((y2Term + vTerm) shr 8).coerceIn(0, 255)
                val g2 = ((y2Term + uTerm) shr 8).coerceIn(0, 255)
                val b2 = ((y2Term + uBlue) shr 8).coerceIn(0, 255)
                val r3 = ((y3Term + vTerm) shr 8).coerceIn(0, 255)
                val g3 = ((y3Term + uTerm) shr 8).coerceIn(0, 255)
                val b3 = ((y3Term + uBlue) shr 8).coerceIn(0, 255)

                val baseIndex = y * width + x
                argb[baseIndex] = (0xFF shl 24) or (r0 shl 16) or (g0 shl 8) or b0
                argb[baseIndex + 1] = (0xFF shl 24) or (r1 shl 16) or (g1 shl 8) or b1
                argb[baseIndex + width] = (0xFF shl 24) or (r2 shl 16) or (g2 shl 8) or b2
                argb[baseIndex + width + 1] = (0xFF shl 24) or (r3 shl 16) or (g3 shl 8) or b3
            }
        }
        return Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888)
    }
}