package com.serenegiant.utils;
/*
 * libcommon
 * utility/helper classes for myself
 *
 * Copyright (c) 2014-2017 saki t_saki@serenegiant.com
 * Copyright (c) 2026 yujing 3373217@qq.com
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */

/**
 * 位运算辅助类
 *
 * @author yujing 3373217@qq.com 2026年06月02日
 */
public final class BitsHelper {
    /**
     * 统计各位序列中置位 bit 的数量
     *
     */
    public static int countBits(byte v) {
        int count = (v & 0x55) + ((v >>> 1) & 0x55);
        count = (count & 0x33) + ((count >>> 2) & 0x33);
        return (count & 0x0f) + ((count >>> 4) & 0x0f);
    }

    /**
     * 统计各位序列中置位 bit 的数量
     *
     */
    public static int countBits(short v) {
        int count = (v & 0x5555) + ((v >>> 1) & 0x5555);
        count = (count & 0x3333) + ((count >>> 2) & 0x3333);
        count = (count & 0x0f0f) + ((count >>> 4) & 0x0f0f);
        return (count & 0x00ff) + ((count >>> 8) & 0x00ff);
    }

    /**
     * 统计各位序列中置位 bit 的数量
     *
     */
    public static int countBits(int v) {
        int count = (v & 0x55555555) + ((v >>> 1) & 0x55555555);
        count = (count & 0x33333333) + ((count >>> 2) & 0x33333333);
        count = (count & 0x0f0f0f0f) + ((count >>> 4) & 0x0f0f0f0f);
        count = (count & 0x00ff00ff) + ((count >>> 8) & 0x00ff00ff);
        return (count & 0x0000ffff) + ((count >>> 16) & 0x0000ffff);
    }

    /**
     * 统计各位序列中置位 bit 的数量
     *
     */
    public static int countBits(long v) {
        long count = (v & 0x5555555555555555L) + ((v >>> 1) & 0x5555555555555555L);
        count = (count & 0x3333333333333333L) + ((count >>> 2) & 0x3333333333333333L);
        count = (count & 0x0f0f0f0f0f0f0f0fL) + ((count >>> 4) & 0x0f0f0f0f0f0f0f0fL);
        count = (count & 0x00ff00ff00ff00ffL) + ((count >>> 8) & 0x00ff00ff00ff00ffL);
        count = (count & 0x0000ffff0000ffffL) + ((count >>> 16) & 0x0000ffff0000ffffL);
        return (int) ((count & 0x00000000ffffffffL) + ((count >>> 32) & 0x00000000ffffffffL));
    }

    /**
     * 获取最大有效位数 MSB（Most Significant Bit）
     *
     */
    public static int MSB(byte v) {
        if (v == 0) return 0;
        v |= (v >>> 1);
        v |= (v >>> 2);
        v |= (v >>> 4);
        return countBits(v) - 1;
    }

    /**
     * 获取最大有效位数 MSB（Most Significant Bit）
     *
     */
    public static int MSB(short v) {
        if (v == 0) return 0;
        v |= (v >>> 1);
        v |= (v >>> 2);
        v |= (v >>> 4);
        v |= (v >>> 8);
        return countBits(v) - 1;
    }

    /**
     * 获取最大有效位数 MSB（Most Significant Bit）
     *
     */
    public static int MSB(int v) {
        if (v == 0) return 0;
        v |= (v >>> 1);
        v |= (v >>> 2);
        v |= (v >>> 4);
        v |= (v >>> 8);
        v |= (v >>> 16);
        return countBits(v) - 1;
    }

    /**
     * 获取最大有效位数 MSB（Most Significant Bit）</br>
     * 置位 bit 中的最高位位置
     *
     */
    public static int MSB(long v) {
        if (v == 0) return 0;
        v |= (v >>> 1);
        v |= (v >>> 2);
        v |= (v >>> 4);
        v |= (v >>> 8);
        v |= (v >>> 16);
        v |= (v >>> 32);
        return countBits(v) - 1;
    }

    /**
     * 获取最小有效位数 LSB（Least Significant Bit）</br>
     * 置位 bit 中的最低位位置
     *
     */
    public static int LSB(byte v) {
        if (v == 0) return 0;
        v |= (v << 1);
        v |= (v << 2);
        v |= (v << 4);
        return 8 - countBits(v);
    }

    /**
     * 获取最小有效位数 LSB（Least Significant Bit）</br>
     * 置位 bit 中的最低位位置
     *
     */
    public static int LSB(short v) {
        if (v == 0) return 0;
        v |= (v << 1);
        v |= (v << 2);
        v |= (v << 4);
        v |= (v << 8);
        return 16 - countBits(v);
    }

    /**
     * 获取最小有效位数 LSB（Least Significant Bit）</br>
     * 置位 bit 中的最低位位置
     *
     */
    public static int LSB(int v) {
        if (v == 0) return 0;
        v |= (v << 1);
        v |= (v << 2);
        v |= (v << 4);
        v |= (v << 8);
        v |= (v << 16);
        return 32 - countBits(v);
    }

    /**
     * 获取最小有效位数 LSB（Least Significant Bit）</br>
     * 置位 bit 中的最低位位置
     *
     */
    public static int LSB(long v) {
        if (v == 0) return 0;
        v |= (v << 1);
        v |= (v << 2);
        v |= (v << 4);
        v |= (v << 8);
        v |= (v << 16);
        v |= (v << 32);
        return 64 - countBits(v);
    }

    /**
     * 求大于等于指定值的最小 2 的幂
     *
     */
    public static int squareBits(byte v) {
        if (v == 0) return 0;
        return 1 << (MSB(v - 1) + 1);
    }

    /**
     * 求大于等于指定值的最小 2 的幂
     *
     */
    public static int squareBits(short v) {
        if (v == 0) return 0;
        return 1 << (MSB(v - 1) + 1);
    }

    /**
     * 求大于等于指定值的最小 2 的幂
     *
     */
    public static int squareBits(int v) {
        if (v == 0) return 0;
        return 1 << (MSB(v - 1) + 1);
    }

    /**
     * 求大于等于指定值的最小 2 的幂
     *
     */
    public static int squareBits(long v) {
        if (v == 0) return 0;
        return 1 << (MSB(v - 1) + 1);
    }

}
