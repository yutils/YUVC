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

import android.text.TextUtils;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

public class BufferHelper {

    private static final char[] HEX = {
            '0', '1', '2', '3',
            '4', '5', '6', '7',
            '8', '9', 'a', 'b',
            'c', 'd', 'e', 'f'};

    private static final int BUF_LEN = 256;

    public static void dump(final String tag,
                            final ByteBuffer buffer, final int offset, final int size) {

        dump(tag, buffer, offset, size, false);
    }

    public static void dump(final String tag,
                            final ByteBuffer _buffer, final int offset, final int _size, final boolean findAnnexB) {

        final byte[] dump = new byte[BUF_LEN];
//		if (DEBUG) Log.i(TAG, "dump:" + buffer);
        if (_buffer == null) return;
        final ByteBuffer buffer = _buffer.duplicate();
        final int n = buffer.limit();
        final int pos = buffer.position();
//		final int cap = buffer.capacity();
//		if (DEBUG) Log.i(TAG, "dump:limit=" + n + ",capacity=" + cap + ",position=" + buffer.position());
        int size = _size;
        if (size > n) size = n;
        buffer.position(offset);
        final StringBuilder sb = new StringBuilder();
        int sz;
        for (int i = offset; i < size; i += BUF_LEN) {
            sz = i + BUF_LEN < size ? BUF_LEN : size - i;
            buffer.get(dump, 0, sz);
            for (int j = 0; j < sz; j++) {
                sb.append(String.format("%02x", dump[j]));
            }
            if (findAnnexB) {
                int index = -1;
                do {
                    index = byteComp(dump, index + 1, ANNEXB_START_MARK, ANNEXB_START_MARK.length);
                    if (index >= 0) {
                        Log.i(tag, "found ANNEXB: start index=" + index);
                    }
                } while (index >= 0);
            }
        }
        Log.i(tag, "dump:" + sb);
    }

    public static void dump(final String tag,
                            final byte[] buffer, final int offset, final int _size, final boolean findAnnexB) {

        final int n = buffer != null ? buffer.length : 0;
        if (n == 0) return;
        int size = _size;
        if (size > n) size = n;
        final StringBuilder sb = new StringBuilder();
        int sz;
        for (int i = offset; i < size; i++) {
            sb.append(String.format("%02x", buffer[i]));
        }
        if (findAnnexB) {
            int index = -1;
            do {
                index = byteComp(buffer, index + 1, ANNEXB_START_MARK, ANNEXB_START_MARK.length);
                if (index >= 0) {
                    Log.i(tag, "found ANNEXB: start index=" + index);
                }
            } while (index >= 0);
        }
        Log.i(tag, "dump:" + sb);
    }

    /**
     * codec specific data的起始标记
     * AnnexB的起始标记与同じ
     * N[00] 00 00 01 (N ≧ 0)
     */
    public static final byte[] ANNEXB_START_MARK = {0, 0, 0, 1,};

    /**
     * byte[]搜索一致先頭索引返回
     *
     * @param array  搜索被byte[]
     * @param search 搜索byte[]
     * @param len    搜索字节数
     * @return 一致时先頭位置、一致否则须-1
     */
    public static int byteComp(final byte[] array, final int offset, final byte[] search, final int len) {
        int index = -1;
        final int n0 = array.length;
        final int ns = search.length;
        if ((n0 >= offset + len) && (ns >= len)) {
            for (int i = offset; i < n0 - len; i++) {
                int j = len - 1;
                while (j >= 0) {
                    if (array[i + j] != search[j]) break;
                    j--;
                }
                if (j < 0) {
                    index = i;
                    break;
                }
            }
        }
        return index;
    }

    /**
     * AnnexB的起始标记(N[00] 00 00 01 (N ≧ 0))探先頭索引返回
     * 返り值0以上情况下、返り值+3payload的先頭位置(nalu header的ず)
     *
     * @return 見若无则負
     */
    public static int findAnnexB(final byte[] data, final int offset) {
        if (data != null) {
            final int len5 = data.length - 5;    // 本当length-3但仅到payload無い的无效视为length-4截止到
            for (int i = offset; i < len5; i++) {
                // 最低3つ連続0x00
                if ((data[i] != 0x00) || (data[i + 1] != 0x00) || (data[i + 2] != 0x00)) {
                    continue;
                }
                // 4つ目0x01则OK
                if (data[i + 3] == 0x01) {
                    return i;
                }
            }
            final int len4 = data.length - 4;    // 本当length-3但仅到payload無い的无效视为length-4截止到
            for (int i = offset; i < len4; i++) {
                // 最低2つ連続0x00否则不行
                if ((data[i] != 0x00) || (data[i + 1] != 0x00)) {
                    continue;
                }
                // 3つ目0x01则OK
                if (data[i + 2] == 0x01) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static final int SIZEOF_FLOAT = 4;

    /**
     * Allocates a direct float buffer, and populates it with the float array data.
     */
    public static FloatBuffer createFloatBuffer(final float[] coords) {
        // Allocate a direct ByteBuffer, using 4 bytes per float, and copy coords into it.
        final ByteBuffer bb = ByteBuffer.allocateDirect(coords.length * SIZEOF_FLOAT);
        bb.order(ByteOrder.nativeOrder());
        final FloatBuffer fb = bb.asFloatBuffer();
        fb.put(coords);
        fb.position(0);
        return fb;
    }

    /**
     * 16進字符串解析ByteBuffer作为返回
     *
     */
    public static ByteBuffer from(final String hexString) throws NumberFormatException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final int n = !TextUtils.isEmpty(hexString) ? hexString.length() : 0;
        for (int i = 0; i < n; i += 2) {
            final int b = Integer.parseInt(hexString.substring(i, i + 2), 16);
            out.write(b);
        }
        return ByteBuffer.wrap(out.toByteArray());
    }

    /**
     * byte配列16進字符串在変換
     *
     */
    public static String toHexString(final byte[] bytes) {
        final int n = (bytes != null) ? bytes.length : 0;
        final StringBuilder sb = new StringBuilder(n * 2 + 2);
        for (int i = 0; i < n; i++) {
            final byte b = bytes[i];
            sb.append(HEX[(0xf0 & b) >>> 4]);
            sb.append(HEX[0x0f & b]);
        }
        return sb.toString();
    }

    /**
     * ByteBuffer16進字符串在変換
     *
     */
    public static String toHexString(final ByteBuffer buffer) {
        if (buffer == null) return null;
        final ByteBuffer _buffer = buffer.duplicate();
        final int n = _buffer.remaining();
        final StringBuilder sb = new StringBuilder(n * 2 + 2);
        for (int i = 0; i < n; i++) {
            final byte b = _buffer.get();
            sb.append(HEX[(0xf0 & b) >>> 4]);
            sb.append(HEX[0x0f & b]);
        }
        return sb.toString();
    }
}
