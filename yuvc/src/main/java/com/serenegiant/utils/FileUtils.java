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

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Environment;
import android.text.TextUtils;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.GregorianCalendar;
import java.util.Locale;

public class FileUtils {
    private static final String TAG = FileUtils.class.getSimpleName();

    public static final String DIR_NAME = "UsbWebCamera";
    private static final SimpleDateFormat mDateTimeFormat = new SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.US);


    public static String getDirName() {
        return TextUtils.isEmpty(DIR_NAME)
                ? "Serenegiant" : DIR_NAME;
    }

    /**
     * 采集用的文件名生成
     *
     * @param type Environment.DIRECTORY_MOVIES / Environment.DIRECTORY_DCIM
     * @param ext  .mp4 .png 或 .jpeg
     * @return 写入出来否则null返回
     */
    public static File getCaptureFile(final Context context,
                                      final String type, final String ext, final int saveTreeId) {

        return getCaptureFile(context, type, null, ext, saveTreeId);
    }

    public static File getCaptureFile(final Context context,
                                      final String type, final String prefix, final String ext, final int saveTreeId) {

        // 保存先的文件名生成
        File result = null;
        final String file_name = (TextUtils.isEmpty(prefix) ? getDateTimeString() : prefix + getDateTimeString()) + ext;
        if ((saveTreeId > 0) && SAFUtils.hasStorageAccess(context, saveTreeId)) {
//			result = SAFUtils.createStorageFile(context, saveTreeId, "*/*", file_name);
            result = SAFUtils.createStorageDir(context, saveTreeId);
            if ((result == null) || !result.canWrite()) {
                Log.w(TAG, "为何写入めん");
                result = null;
            }
            if (result != null) {
                result = new File(result, getDirName());
            }
        }
        if (result == null) {
            // 主外部回退到存储(WRITE_EXTERNAL_STORAGE若无失败)
            final File dir = getCaptureDir(context, type, 0);
            if (dir != null) {
                dir.mkdirs();
                if (dir.canWrite()) {
                    result = dir;
                }
            }
        }
        if (result != null) {
            result = new File(result, file_name);
        }
//		Log.i(TAG, "getCaptureFile:result=" + result);
        return result;
    }

    @SuppressLint("NewApi")
    public static File getCaptureDir(final Context context,
                                     final String type, final int saveTreeId) {

//		Log.i(TAG, "getCaptureDir:saveTreeId=" + saveTreeId + ", context=" + context);
        File result = null;
        if ((saveTreeId > 0) && SAFUtils.hasStorageAccess(context, saveTreeId)) {
            result = SAFUtils.createStorageDir(context, saveTreeId);
//			Log.i(TAG, "getCaptureDir:createStorageDir=" + result);
        }
        final File dir = result != null
                ? new File(result, getDirName())
                : new File(Environment.getExternalStoragePublicDirectory(type), getDirName());
        dir.mkdirs();    // Nexus5だ与路径全部存在不与值正确返不会传来，故路径生成
//		Log.i(TAG, "getCaptureDir:" + result);
        if (dir.canWrite()) {
            return dir;
        }
        return null;
    }

    /**
     * 当前的日时表字符串获取
     *
     */
    public static String getDateTimeString() {
        final GregorianCalendar now = new GregorianCalendar();
        return mDateTimeFormat.format(now.getTime());
    }


    public static String getExternalMounts() {
        String externalpath = null;
        String internalpath = "";

        final Runtime runtime = Runtime.getRuntime();
        try {
            String line;
            final Process proc = runtime.exec("mount");
            final BufferedReader br = new BufferedReader(
                    new InputStreamReader(proc.getInputStream()));
            while ((line = br.readLine()) != null) {
//    			Log.i(TAG, "getExternalMounts:" + line);
                if (line.contains("secure")) continue;
                if (line.contains("asec")) continue;

                if (line.contains("fat")) {//external card
                    final String[] columns = line.split(" ");
                    if (columns != null && (columns.length > 1) && !TextUtils.isEmpty(columns[1])) {
                        externalpath = columns[1];
                        if (!externalpath.endsWith("/")) {
                            externalpath = externalpath + "/";
                        }
                    }
                } else if (line.contains("fuse")) {//internal storage
                    final String[] columns = line.split(" ");
                    if (columns != null && columns.length > 1) {
                        internalpath = internalpath.concat("[" + columns[1] + "]");
                    }
                }
            }
        } catch (final Exception e) {
            e.printStackTrace();
        }
//		Log.i(TAG, "Path of sd card external: " + externalpath);
//		Log.i(TAG, "Path of internal memory: " + internalpath);
        return externalpath;
    }

    // 外部存储的空闲容量的制限(1分在10MB视为。実際7〜8MB)
    public static final float FREE_RATIO = 0.03f;                    // 空闲領域3%比大若有效OK
    public static final float FREE_SIZE_OFFSET = 20 * 1024 * 1024;
    public static final float FREE_SIZE = 300 * 1024 * 1024;        // 空闲領域300MB以上则OK
    public static final float FREE_SIZE_MINUTE = 40 * 1024 * 1024;    // 1分当たり的動画容量(5Mbps以38MB左右所以)
    public static long CHECK_INTERVAL = 45 * 1000L;    // 空闲容量,EOS的检查间隔[毫秒](=45秒)

    /**
     * 存储的信息获取
     *
     * @return 若无法访问null
     */

    public static StorageInfo getStorageInfo(final Context context,
                                             final String type, final int save_tree_id) {

        if (context != null) {
            try {
                // 外部保存領域写入可能場合
                // 外部没有存储权限null返会来
                final File dir = getCaptureDir(context, type, save_tree_id);
//					Log.i(TAG, "checkFreeSpace:dir=" + dir);
                if (dir != null) {
                    final float freeSpace = dir.canWrite() ? dir.getUsableSpace() : 0;
                    return new StorageInfo(dir.getTotalSpace(), (long) freeSpace);
                }
            } catch (final Exception e) {
                Log.w("getStorageInfo:", e);
            }
        }
        return null;
    }

    /**
     * 主外部存储的空闲容量的检查
     * 主外部存储的空闲容量FREE_RATIO(5%)以上かつFREE_SIZE(20MB)以上则true返回
     *
     * @return 使用可能若true
     */
    public static boolean checkFreeSpace(final Context context,
                                         final long max_duration, final long start_time, final int save_tree_id) {
//		Log.i(TAG, "checkFreeSpace:save_tree_id=" + save_tree_id + ", context=" + context);
        if (context == null) return false;
        return checkFreeSpace(context, FREE_RATIO,
                max_duration > 0    // 最大録画時間設定已時
                        ? (max_duration - (System.currentTimeMillis() - start_time)) / 60000.f
                          * FREE_SIZE_MINUTE + FREE_SIZE_OFFSET
                        : FREE_SIZE, save_tree_id);
    }

    /**
     * 主外部存储的空闲容量的检查
     *
     * @param ratio   空闲容量的割合(0-1]
     * @param minFree 最小空闲容量[字节]
     * @return 使用可能若true
     */
    public static boolean checkFreeSpace(final Context context,
                                         final float ratio, final float minFree, final int save_tree_id) {

//    	if (DEBUG) Log.v(TAG, String.format("checkFreeSpace:ratio=%f,min=%f", ratio, minFree));
//		Log.i(TAG, "checkFreeSpace:context=" + context + ", save_tree_id=" + save_tree_id);
        if (context == null) return false;
        boolean result = false;
        try {
//			Log.v("checkFreeSpace", "getExternalStorageState=" + Environment.getExternalStorageState());
//			final String state = Environment.getExternalStorageState();
//			if (Environment.MEDIA_MOUNTED.equals(state) ||
//				!Environment.MEDIA_MOUNTED_READ_ONLY.equals(state)) {
            // 外部保存領域写入可能場合
            // 外部没有存储权限null返会来
            final File dir = getCaptureDir(context, Environment.DIRECTORY_DCIM, save_tree_id);
//				Log.i(TAG, "checkFreeSpace:dir=" + dir);
            if (dir != null) {
                final float freeSpace = dir.canWrite() ? dir.getUsableSpace() : 0;
                if (dir.getTotalSpace() > 0) {
                    result = (freeSpace / dir.getTotalSpace() > ratio) || (freeSpace > minFree);
                }
            }
//				Log.v("checkFreeSpace:", "freeSpace=" + freeSpace);
//				Log.v("checkFreeSpace:", "getTotalSpace=" + dir.getTotalSpace());
//				Log.v("checkFreeSpace:", "result=" + result);
//			}
        } catch (final Exception e) {
            Log.w("checkFreeSpace:", e);
        }
        return result;
    }

    /**
     * 使用可能空闲容量获取
     *
     * @param type Environment.DIRECTORY_DCIM等
     */
    public static long getAvailableFreeSpace(final Context context,
                                             final String type, final int save_tree_id) {

        long result = 0;
        if (context != null) {
            final File dir = getCaptureDir(context, type, save_tree_id);
            if (dir != null) {
                result = dir.canWrite() ? dir.getUsableSpace() : 0;
            }
        }
        return result;
    }

    /**
     * 使用可能空闲容量的割合获取
     *
     * @param type Environment.DIRECTORY_DCIM等
     */
    public static float getFreeRatio(final Context context,
                                     final String type, final int save_tree_id) {

        if (context != null) {
            final File dir = getCaptureDir(context, type, save_tree_id);
            if (dir != null) {
                final float freeSpace = dir.canWrite() ? dir.getUsableSpace() : 0;
                if (dir.getTotalSpace() > 0) {
                    return freeSpace / dir.getTotalSpace();
                }
            }
        }
        return 0;
    }

    /**
     * 文件名末尾的扩展名移除
     *
     */
    public static String removeFileExtension(final String path) {
        final int ix = !TextUtils.isEmpty(path) ? path.lastIndexOf(".") : -1;
        if (ix > 0) {
            return path.substring(0, ix);
        } else {
            return path;
        }
    }

    /**
     * 文件名末尾的扩展名置換
     * pathnull或空字符则何也不
     * 扩展名若无新い扩展名付与
     *
     * @param newExt 点带的扩展名字符串
     */
    public static String replaceFileExtension(final String path,
                                              final String newExt) {
        if (!TextUtils.isEmpty(path)) {
            final int ix = path.lastIndexOf(".");
            if (ix > 0) {
                return path.substring(0, ix) + newExt;
            } else {
                return path + newExt;
            }
        }
        return path;    // == null or empty string
    }
}
