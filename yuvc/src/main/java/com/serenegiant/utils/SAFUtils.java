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
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.os.StatFs;
import android.provider.DocumentsContract;
import android.text.TextUtils;
import android.util.Log;

import androidx.documentfile.provider.DocumentFile;
import androidx.fragment.app.FragmentActivity;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

public class SAFUtils {
    private static final String TAG = SAFUtils.class.getSimpleName();

//********************************************************************************
// Storage Access Framework相关
//********************************************************************************

    /**
     * 用于在 Activity 或 Fragment 的 #onActivityResult 中处理
     * Storage Access Framework 相关逻辑的 delegater
     */
    public interface handleOnResultDelegater {
        boolean onResult(final int requestCode, final Uri uri, final Intent data);

        void onFailed(final int requestCode, final Intent data);
    }

    /**
     * 通过 delegater 处理 Activity 或 Fragment 的 #onActivityResult 的辅助方法
     *
     * @return true if successfully handled, false otherwise
     */
    public static boolean handleOnResult(final Context context,
                                         final int requestCode, final int resultCode,
                                         final Intent data, final SAFUtils.handleOnResultDelegater delegater) {

        if (data != null) {
            if (resultCode == Activity.RESULT_OK) {
                final Uri uri = data.getData();
                if (uri != null) {
                    try {
                        return delegater.onResult(requestCode, uri, data);
                    } catch (final Exception e) {
                        Log.w(TAG, e);
                    }
                }
            }
        }
        try {
            clearUri(context, getKey(requestCode));
            delegater.onFailed(requestCode, data);
        } catch (final Exception e) {
            Log.w(TAG, e);
        }
        return false;
    }

    /**
     * 根据请求码生成保存 uri 时使用的 SharedPreferences 键名
     *
     */

    private static String getKey(final int requestCode) {
        return String.format(Locale.US, "SDUtils-%d", requestCode);    // XXX 为保持兼容性此处保留 SDUtils 名称
    }

    /**
     * 将 uri 保存到 SharedPreferences
     *
     */
    private static void saveUri(final Context context,
                                final String key, final Uri uri) {
        final SharedPreferences pref = context.getSharedPreferences(context.getPackageName(), 0);
        if (pref != null) {
            pref.edit().putString(key, uri.toString()).apply();
        }
    }

    /**
     * 获取 SharedPreferences 中保存的 uri
     *
     */

    private static Uri loadUri(final Context context, final String key) {
        Uri result = null;
        final SharedPreferences pref = context.getSharedPreferences(context.getPackageName(), 0);
        if ((pref != null) && pref.contains(key)) {
            try {
                result = Uri.parse(pref.getString(key, null));
            } catch (final Exception e) {
                Log.w(TAG, e);
            }
        }
        return result;
    }

    /**
     * 清除 SharedPreferences 中保存的 uri
     *
     */
    private static void clearUri(final Context context, final String key) {
        final SharedPreferences pref = context.getSharedPreferences(context.getPackageName(), 0);
        if ((pref != null) && pref.contains(key)) {
            try {
                pref.edit().remove(key).apply();
            } catch (final Exception e) {
                Log.w(TAG, e);
            }
        }
    }

    /**
     * 请求用于读取文件的 Uri
     * KitKat 及以后需对每个文件单独请求权限时
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.KITKAT)
    public static void requestOpenDocument(final Activity activity,
                                           final String mime, final int requestCode) {

        if (BuildCheck.isKitKat()) {
            activity.startActivityForResult(prepareOpenDocumentIntent(mime), requestCode);
        }
    }

    /**
     * 请求用于读取文件的 Uri
     * KitKat 及以后需对每个文件单独请求权限时
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.KITKAT)
    public static void requestOpenDocument(final FragmentActivity activity,
                                           final String mime, final int requestCode) {

        if (BuildCheck.isKitKat()) {
            activity.startActivityForResult(prepareOpenDocumentIntent(mime), requestCode);
        }
    }

    /**
     * 请求用于读取文件的 Uri
     * KitKat 及以后需对每个文件单独请求权限时
     *
     */
    @Deprecated
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.KITKAT)
    public static void requestOpenDocument(final android.app.Fragment fragment,
                                           final String mime, final int requestCode) {

        if (BuildCheck.isKitKat()) {
            fragment.startActivityForResult(prepareOpenDocumentIntent(mime), requestCode);
        }
    }

    /**
     * 请求用于读取文件的 Uri
     * KitKat 及以后需对每个文件单独请求权限时
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.KITKAT)
    public static void requestOpenDocument(final androidx.fragment.app.Fragment fragment,
                                           final String mime, final int requestCode) {

        if (BuildCheck.isKitKat()) {
            fragment.startActivityForResult(prepareOpenDocumentIntent(mime), requestCode);
        }
    }

    /**
     * 请求用于读取文件的 Uri 的辅助方法
     * KitKat 及以后需对每个文件单独请求权限时
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.KITKAT)
    private static Intent prepareOpenDocumentIntent(final String mime) {
        final Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType(mime);
        return intent;
    }

    /**
     * 请求用于保存文件的 Uri
     * KitKat 及以后需对每个文件单独请求权限时
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.KITKAT)
    public static void requestCreateDocument(final Activity activity,
                                             final String mime, final int requestCode) {

        if (BuildCheck.isKitKat()) {
            activity.startActivityForResult(prepareCreateDocument(mime, null), requestCode);
        }
    }

    /**
     * 请求用于保存文件的 Uri
     * KitKat 及以后需对每个文件单独请求权限时
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.KITKAT)
    public static void requestCreateDocument(final Activity activity,
                                             final String mime, final String defaultName, final int requestCode) {

        if (BuildCheck.isKitKat()) {
            activity.startActivityForResult(prepareCreateDocument(mime, defaultName), requestCode);
        }
    }

    /**
     * 请求用于保存文件的 Uri
     * KitKat 及以后需对每个文件单独请求权限时
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.KITKAT)
    public static void requestCreateDocument(final FragmentActivity activity,
                                             final String mime, final int requestCode) {

        if (BuildCheck.isKitKat()) {
            activity.startActivityForResult(prepareCreateDocument(mime, null), requestCode);
        }
    }

    /**
     * 请求用于保存文件的 Uri
     * KitKat 及以后需对每个文件单独请求权限时
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.KITKAT)
    public static void requestCreateDocument(final FragmentActivity activity,
                                             final String mime, final String defaultName, final int requestCode) {

        if (BuildCheck.isKitKat()) {
            activity.startActivityForResult(prepareCreateDocument(mime, defaultName), requestCode);
        }
    }

    /**
     * 请求用于保存文件的 Uri
     * KitKat 及以后需对每个文件单独请求权限时
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.KITKAT)
    public static void requestCreateDocument(final android.app.Fragment fragment,
                                             final String mime, final int requestCode) {

        if (BuildCheck.isKitKat()) {
            fragment.startActivityForResult(prepareCreateDocument(mime, null), requestCode);
        }
    }

    /**
     * 请求用于保存文件的 Uri
     * KitKat 及以后需对每个文件单独请求权限时
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.KITKAT)
    public static void requestCreateDocument(final android.app.Fragment fragment,
                                             final String mime, final String defaultName, final int requestCode) {

        if (BuildCheck.isKitKat()) {
            fragment.startActivityForResult(prepareCreateDocument(mime, defaultName), requestCode);
        }
    }

    /**
     * 请求用于保存文件的 Uri
     * KitKat 及以后需对每个文件单独请求权限时
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.KITKAT)
    public static void requestCreateDocument(final androidx.fragment.app.Fragment fragment,
                                             final String mime, final int requestCode) {

        if (BuildCheck.isKitKat()) {
            fragment.startActivityForResult(prepareCreateDocument(mime, null), requestCode);
        }
    }

    /**
     * 请求用于保存文件的 Uri
     * KitKat 及以后需对每个文件单独请求权限时
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.KITKAT)
    public static void requestCreateDocument(final androidx.fragment.app.Fragment fragment,
                                             final String mime, final String defaultName, final int requestCode) {

        if (BuildCheck.isKitKat()) {
            fragment.startActivityForResult(prepareCreateDocument(mime, defaultName), requestCode);
        }
    }

    /**
     * 请求用于保存文件的 Uri 的辅助方法
     * KitKat 及以后需对每个文件单独请求权限时
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.KITKAT)
    private static Intent prepareCreateDocument(final String mime, final String defaultName) {
        final Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType(mime);
        if (!TextUtils.isEmpty(defaultName)) {
            intent.putExtra(Intent.EXTRA_TITLE, defaultName);
        }
        return intent;
    }

    /**
     * 文件删除请求
     * KitKat 及以后需对每个文件单独请求权限时
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.KITKAT)
    public static boolean requestDeleteDocument(final Context context, final Uri uri) {
        try {
            return BuildCheck.isKitKat()
                    && DocumentsContract.deleteDocument(context.getContentResolver(), uri);
        } catch (final FileNotFoundException e) {
            return false;
        }
    }

    /**
     * requestCode 对应的 Uri 是否可访问
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.KITKAT)
    public static boolean hasStorageAccess(final Context context,
                                           final int requestCode) {

        boolean found = false;
        if (BuildCheck.isLollipop()) {
            final Uri uri = loadUri(context, getKey(requestCode));
            if (uri != null) {
                // 获取持久持有的 Uri 权限列表
                final List<UriPermission> list
                        = context.getContentResolver().getPersistedUriPermissions();
                for (final UriPermission item : list) {
                    if (item.getUri().equals(uri)) {
                        // 已持久持有 requestCode 对应 Uri 权限时
                        found = true;
                        break;
                    }
                }
            }
        }
        return found;
    }

    /**
     * requestCode对应Uri的访问要求执行
     *
     * @return 若已有对应 Uri 则返回，否则请求权限并返回 null
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    public static Uri requestStorageAccess(final Activity activity,
                                           final int requestCode) {

        if (BuildCheck.isLollipop()) {
            final Uri uri = getStorageUri(activity, requestCode);
            if (uri == null) {
                // requestCode对应Uri的权限保持未时要求null返回
                activity.startActivityForResult(prepareStorageAccessPermission(), requestCode);
            }
            return uri;
        }
        return null;
    }

    /**
     * requestCode对应Uri的访问要求执行
     *
     * @return 若已有对应 Uri 则返回，否则请求权限并返回 null
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    public static Uri requestStorageAccess(final FragmentActivity activity,
                                           final int requestCode) {

        if (BuildCheck.isLollipop()) {
            final Uri uri = getStorageUri(activity, requestCode);
            if (uri == null) {
                // requestCode对应Uri的权限保持未时要求null返回
                activity.startActivityForResult(prepareStorageAccessPermission(), requestCode);
            }
            return uri;
        }
        return null;
    }

    /**
     * requestCode对应Uri的访问要求执行
     *
     * @return 若已有对应 Uri 则返回，否则请求权限并返回 null
     */
    @Deprecated
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    public static Uri requestStorageAccess(final android.app.Fragment fragment,
                                           final int requestCode) {

        final Uri uri = getStorageUri(fragment.getActivity(), requestCode);
        if (uri == null) {
            // requestCode对应Uri的权限保持未时要求null返回
            fragment.startActivityForResult(prepareStorageAccessPermission(), requestCode);
        }
        return uri;
    }

    /**
     * requestCode对应Uri的访问要求执行
     *
     * @return 若已有对应 Uri 则返回，否则请求权限并返回 null
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    public static Uri requestStorageAccess(final androidx.fragment.app.Fragment fragment,
                                           final int requestCode) {

        if (BuildCheck.isLollipop()) {
            final Activity activity = fragment.getActivity();
            final Uri uri = activity != null ? getStorageUri(activity, requestCode) : null;
            if (uri == null) {
                // requestCode对应Uri的权限保持未时要求null返回
                fragment.startActivityForResult(prepareStorageAccessPermission(), requestCode);
            }
            return uri;
        }
        return null;
    }

    /**
     * requestCode对应Uri存在并已恒常的有权限则使用它返回, 否则null返回
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)

    public static Uri getStorageUri(final Context context,
                                    final int requestCode) {

        if (BuildCheck.isLollipop()) {
            final Uri uri = loadUri(context, getKey(requestCode));
            if (uri != null) {
                boolean found = false;
                // 获取持久持有的 Uri 权限列表
                final List<UriPermission> list
                        = context.getContentResolver().getPersistedUriPermissions();
                for (final UriPermission item : list) {
                    if (item.getUri().equals(uri)) {
                        // 已持久持有 requestCode 对应 Uri 权限时
                        found = true;
                        break;
                    }
                }
                if (found) {
                    return uri;
                }
            }
        }
        return null;
    }

    /**
     * requestStorageAccess内部实现
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    private static Intent prepareStorageAccessPermission() {
        return new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
    }

    /**
     * 恒常的访问以能够有权限请求
     *
     */

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    public static Uri requestStorageAccessPermission(final Context context,
                                                     final int requestCode, final Uri treeUri) {

        return requestStorageAccessPermission(context,
                requestCode, treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
    }

    /**
     * 恒常的访问以能够有权限请求
     *
     */

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    public static Uri requestStorageAccessPermission(final Context context,
                                                     final int requestCode, final Uri treeUri, final int flags) {

        if (BuildCheck.isLollipop()) {
            context.getContentResolver().takePersistableUriPermission(treeUri, flags);
            saveUri(context, getKey(requestCode), treeUri);
            return treeUri;
        } else {
            return null;
        }
    }

    /**
     * 恒常的访问能够获取时权限释放
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    public static void releaseStorageAccessPermission(final Context context,
                                                      final int requestCode) {

        if (BuildCheck.isLollipop()) {
            final String key = getKey(requestCode);
            final Uri uri = loadUri(context, key);
            if (uri != null) {
                context.getContentResolver().releasePersistableUriPermission(uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                clearUri(context, key);
            }
        }
    }

    //================================================================================
    public interface FileFilter {
        boolean accept(final DocumentFile file);
    }

    /**
     * 指定的id对应Uri存在时对应DocumentFile返回
     *
     */

    public static DocumentFile getStorage(final Context context,
                                          final int treeId) throws IOException {

        return getStorage(context, treeId, null);
    }

    /**
     * 指定的id对应Uri存在且写入可能若是则下在目录生成
     * そ的目录表示DocumentFile对象返回
     *
     * @param dirs 斜杠(`/`)以分隔らた路径字符串
     * @return 最下的到目录对应DocumentFile, Uri存在不时或写入めい时null
     */

    public static DocumentFile getStorage(final Context context,
                                          final int treeId, final String dirs) throws IOException {

        if (BuildCheck.isLollipop()) {
            final Uri treeUri = getStorageUri(context, treeId);
            if (treeUri != null) {
                DocumentFile tree = DocumentFile.fromTreeUri(context, treeUri);
                if (!TextUtils.isEmpty(dirs)) {
                    final String[] dir = dirs.split("/");
                    for (final String d : dir) {
                        if (!TextUtils.isEmpty(d)) {
                            final DocumentFile t = tree.findFile(d);
                            if ((t != null) && t.isDirectory()) {
                                // 已经存在正在時何也不
                                tree = t;
                            } else if (t == null) {
                                if (tree.canWrite()) {
                                    // 存在不时目录生成
                                    tree = tree.createDirectory(d);
                                } else {
                                    throw new IOException("can't create directory");
                                }
                            } else {
                                throw new IOException("can't create directory, file with same name already exists");
                            }
                        }
                    }
                }
                return tree;
            }
        }
        return null;
    }

    /**
     * 指定的DocumentFile写入可能若是则下在目录生成
     * そ的目录表示DocumentFile对象返回
     *
     * @return 写入若无法读取null
     */
    public static DocumentFile getStorage(final Context context,
                                          final DocumentFile parent, final String dirs)
            throws IOException {

        DocumentFile tree = parent;
        if (!TextUtils.isEmpty(dirs)) {
            final String[] dir = dirs.split("/");
            for (final String d : dir) {
                if (!TextUtils.isEmpty(d)) {
                    final DocumentFile t = tree.findFile(d);
                    if ((t != null) && t.isDirectory()) {
                        // 已经存在正在時何也不
                        tree = t;
                    } else if (t == null) {
                        if (tree.canWrite()) {
                            // 存在不时目录生成
                            tree = tree.createDirectory(d);
                        } else {
                            throw new IOException("can't create directory");
                        }
                    } else {
                        throw new IOException("can't create directory, file with same name already exists");
                    }
                }
            }
        }
        return tree;
    }

    /**
     * 指定的目录配下在存在处理的文件列表获取
     *
     * @param filter null则存在处理的文件全部追加
     */

    public static Collection<DocumentFile> listFiles(final Context context,
                                                     final DocumentFile dir,
                                                     final SAFUtils.FileFilter filter) throws IOException {

        final Collection<DocumentFile> result = new ArrayList<>();
        if (dir.isDirectory()) {
            final DocumentFile[] files = dir.listFiles();
            for (final DocumentFile file : files) {
                if ((filter == null) || (filter.accept(file))) {
                    result.add(file);
                }
            }
        }
        return result;
    }

    /**
     * 总容量与空闲容量返回
     * 不是目录情况或访问出来い情况null返回
     *
     */
    @SuppressLint("NewApi")

    public static StorageInfo getStorageInfo(final Context context,
                                             final DocumentFile dir) {

        try {
            final String path = UriHelper.getPath(context, dir.getUri());
            if (path != null) {
                // FIXME 如果主存储的場合访问権無也容量获取也许可以
                final File file = new File(path);
                if (file.isDirectory() && file.canRead()) {
                    final long total = file.getTotalSpace();
                    long free = file.getFreeSpace();
                    if (free < file.getUsableSpace()) {
                        free = file.getUsableSpace();
                    }
                    return new StorageInfo(total, free);
                }
            }
        } catch (final Exception e) {
            // ignore
        }
        if (BuildCheck.isJellyBeanMR2()) {
            try {
                final String path = UriHelper.getPath(context, dir.getUri());
                final StatFs fs = new StatFs(path);
                return new StorageInfo(fs.getTotalBytes(), fs.getAvailableBytes());
            } catch (final Exception e) {
                // ignore
            }
        }
        return null;
    }

    /**
     * 指定的Uri存在时对应处理的文件参照用于的DocumentFile对象生成
     *
     */

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    public static DocumentFile getStorageFile(final Context context,
                                              final int treeId, final String mime, final String name) throws IOException {

        return getStorageFile(context, treeId, null, mime, name);
    }

    /**
     * 指定的Uri存在时对应处理的文件参照用于的DocumentFile对象生成
     *
     */

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    public static DocumentFile getStorageFile(final Context context,
                                              final int treeId, final String dirs,
                                              final String mime, final String name) throws IOException {

        if (BuildCheck.isLollipop()) {
            final DocumentFile tree = getStorage(context, treeId, dirs);
            if (tree != null) {
                final DocumentFile file = tree.findFile(name);
                if (file != null) {
                    if (file.isFile()) {
                        return file;
                    } else {
                        throw new IOException("directory with same name already exists");
                    }
                } else {
                    return tree.createFile(mime, name);
                }
            }
        }
        return null;
    }

    /**
     * 指定的DocumentFile下在文件生成
     * dirsnull或空字符串则DocumentFile#createFile调用的与同じ
     *
     */
    public static DocumentFile getStorageFile(final Context context,
                                              final DocumentFile parent, final String dirs,
                                              final String mime, final String name) throws IOException {

        final DocumentFile tree = getStorage(context, parent, dirs);
        if (tree != null) {
            final DocumentFile file = tree.findFile(name);
            if (file != null) {
                if (file.isFile()) {
                    return file;
                } else {
                    throw new IOException("directory with same name already exists");
                }
            } else {
                return tree.createFile(mime, name);
            }
        }
        return null;
    }

    /**
     * 指定的Uri存在时在そ下在输出用文件生成OutputStream作为返回
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    public static OutputStream getStorageOutputStream(final Context context,
                                                      final int treeId,
                                                      final String mime, final String name) throws IOException {

        return getStorageOutputStream(context, treeId, null, mime, name);
    }

    /**
     * 指定的Uri存在时在そ下在输出用文件生成OutputStream作为返回
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    public static OutputStream getStorageOutputStream(final Context context,
                                                      final int treeId, final String dirs,
                                                      final String mime, final String name) throws IOException {

        if (BuildCheck.isLollipop()) {
            final DocumentFile tree = getStorage(context, treeId, dirs);
            if (tree != null) {
                final DocumentFile file = tree.findFile(name);
                if (file != null) {
                    if (file.isFile()) {
                        return context.getContentResolver().openOutputStream(
                                file.getUri());
                    } else {
                        throw new IOException("directory with same name already exists");
                    }
                } else {
                    return context.getContentResolver().openOutputStream(
                            tree.createFile(mime, name).getUri());
                }
            }
        }
        throw new FileNotFoundException();
    }

    /**
     * 指定的Uri存在时在そ下在输出用文件生成OutputStream作为返回
     *
     */
    public static OutputStream getStorageOutputStream(final Context context,
                                                      final DocumentFile parent, final String dirs,
                                                      final String mime, final String name) throws IOException {

        final DocumentFile tree = getStorage(context, parent, dirs);
        if (tree != null) {
            final DocumentFile file = tree.findFile(name);
            if (file != null) {
                if (file.isFile()) {
                    return context.getContentResolver().openOutputStream(
                            file.getUri());
                } else {
                    throw new IOException("directory with same name already exists");
                }
            } else {
                return context.getContentResolver().openOutputStream(
                        tree.createFile(mime, name).getUri());
            }
        }
        throw new FileNotFoundException();
    }

    /**
     * 指定的Uri存在时在そ下在输入用文件生成InputStream作为返回
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    public static InputStream getStorageInputStream(final Context context,
                                                    final int treeId,
                                                    final String mime, final String name) throws IOException {

        return getStorageInputStream(context, treeId, null, mime, name);
    }

    /**
     * 指定的Uri存在时在そ下的输入用文件InputStream作为返回
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    public static InputStream getStorageInputStream(final Context context,
                                                    final int treeId, final String dirs,
                                                    final String mime, final String name) throws IOException {

        if (BuildCheck.isLollipop()) {
            final DocumentFile tree = getStorage(context, treeId, dirs);
            if (tree != null) {
                final DocumentFile file = tree.findFile(name);
                if (file != null) {
                    if (file.isFile()) {
                        return context.getContentResolver().openInputStream(
                                file.getUri());
                    } else {
                        throw new IOException("directory with same name already exists");
                    }
                }
            }
        }
        throw new FileNotFoundException();
    }

    /**
     * 指定的Uri存在时在そ下在输出用文件生成OutputStream作为返回
     *
     */
    public static InputStream getStorageInputStream(final Context context,
                                                    final DocumentFile parent, final String dirs,
                                                    final String mime, final String name) throws IOException {

        final DocumentFile tree = getStorage(context, parent, dirs);
        if (tree != null) {
            final DocumentFile file = tree.findFile(name);
            if (file != null) {
                if (file.isFile()) {
                    return context.getContentResolver().openInputStream(
                            file.getUri());
                } else {
                    throw new IOException("directory with same name already exists");
                }
            }
        }
        throw new FileNotFoundException();
    }

    /**
     * 指定的Uri存在时在そ下在输入用文件生成入输出用的文件描述符返回
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    public static ParcelFileDescriptor getStorageFileFD(final Context context,
                                                        final int treeId, final String dirs,
                                                        final String mime, final String name) throws IOException {

        if (BuildCheck.isLollipop()) {
            final DocumentFile tree = getStorage(context, treeId, dirs);
            if (tree != null) {
                final DocumentFile file = tree.findFile(name);
                if (file != null) {
                    if (file.isFile()) {
                        return context.getContentResolver().openFileDescriptor(
                                file.getUri(), "rw");
                    } else {
                        throw new IOException("directory with same name already exists");
                    }
                } else {
                    return context.getContentResolver().openFileDescriptor(
                            tree.createFile(mime, name).getUri(), "rw");
                }
            }
        }
        throw new FileNotFoundException();
    }

    /**
     * 指定的DocumentFile的表示目录存在若已入输出用的文件描述符返回
     *
     */
    public static ParcelFileDescriptor getStorageFileFD(final Context context,
                                                        final DocumentFile parent, final String dirs,
                                                        final String mime, final String name) throws IOException {

        final DocumentFile tree = getStorage(context, parent, dirs);
        if (tree != null) {
            final DocumentFile file = tree.findFile(name);
            if (file != null) {
                if (file.isFile()) {
                    return context.getContentResolver().openFileDescriptor(
                            file.getUri(), "rw");
                } else {
                    throw new IOException("directory with same name already exists");
                }
            } else {
                return context.getContentResolver().openFileDescriptor(
                        tree.createFile(mime, name).getUri(), "rw");
            }
        }
        throw new FileNotFoundException();
    }

//================================================================================

    /**
     * 指定的id对应Uri存在时在そ下在文件生成用于的path返回
     *
     */

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    public static File createStorageDir(final Context context,
                                        final int treeId) {

        if (BuildCheck.isLollipop()) {
            final Uri treeUri = getStorageUri(context, treeId);
            if (treeUri != null) {
                final DocumentFile saveTree = DocumentFile.fromTreeUri(context, treeUri);
                final String path = UriHelper.getPath(context, saveTree.getUri());
                if (!TextUtils.isEmpty(path)) {
                    return new File(path);
                }
            }
        }
        return null;
    }

    /**
     * 指定的id对应Uri存在时在そ下在指定的File生成返回
     *
     */

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    public static File createStorageFile(final Context context,
                                         final int treeId, final String mime, final String fileName) {

        return createStorageFile(context, getStorageUri(context, treeId), mime, fileName);
    }

    /**
     * 指定的Uri存在时在そ下在文件生成用于的path返回
     *
     */

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    public static File createStorageFile(final Context context,
                                         final Uri treeUri, final String mime, final String fileName) {
        Log.i(TAG, "createStorageFile:" + fileName);

        if (BuildCheck.isLollipop()) {
            if ((treeUri != null) && !TextUtils.isEmpty(fileName)) {
                final DocumentFile saveTree = DocumentFile.fromTreeUri(context, treeUri);
                final DocumentFile target = saveTree.createFile(mime, fileName);
                final String path = UriHelper.getPath(context, target.getUri());
                if (!TextUtils.isEmpty(path)) {
                    return new File(path);
                }
            }
        }
        return null;
    }

    /**
     * 指定的id对应Uri存在时在そ下在生成时文件的raw文件描述符返回
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    public static int createStorageFileFD(final Context context,
                                          final int treeId, final String mime, final String fileName) {

        Log.i(TAG, "createStorageFileFD:" + fileName);
        return createStorageFileFD(context, getStorageUri(context, treeId), mime, fileName);
    }

    /**
     * 指定的id对应Uri存在时在そ下在生成时文件的raw文件描述符返回
     *
     */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.LOLLIPOP)
    public static int createStorageFileFD(final Context context,
                                          final Uri treeUri, final String mime, final String fileName) {

        Log.i(TAG, "createStorageFileFD:" + fileName);
        if (BuildCheck.isLollipop()) {
            if ((treeUri != null) && !TextUtils.isEmpty(fileName)) {
                final DocumentFile saveTree = DocumentFile.fromTreeUri(context, treeUri);
                final DocumentFile target = saveTree.createFile(mime, fileName);
                try {
                    final ParcelFileDescriptor fd
                            = context.getContentResolver().openFileDescriptor(target.getUri(), "rw");
                    return fd != null ? fd.getFd() : 0;
                } catch (final FileNotFoundException e) {
                    Log.w(TAG, e);
                }
            }
        }
        return 0;
    }

    /**
     * 指定的DocumentFile指表示文件夹的下在指定的相対路径的目录階層生成
     * 文件夹存在未时在写入可能否则IOException抛出
     *
     */
    public static DocumentFile getDocumentFile(Context context,
                                               final DocumentFile baseDoc, final String dirs)
            throws IOException {

        DocumentFile tree = baseDoc;
        if (!TextUtils.isEmpty(dirs)) {
            final String[] dir = dirs.split("/");
            for (final String d : dir) {
                if (!TextUtils.isEmpty(d)) {
                    final DocumentFile t = tree.findFile(d);
                    if ((t != null) && t.isDirectory()) {
                        // 已经存在正在時何也不
                        tree = t;
                    } else if (t == null) {
                        if (tree.canWrite()) {
                            // 存在不时目录生成
                            tree = tree.createDirectory(d);
                        } else {
                            throw new IOException("can't create directory");
                        }
                    } else {
                        throw new IOException("can't create directory, file with same name already exists");
                    }
                }
            }
        }
        return tree;
    }

    /**
     * 指定的UriDocumentFile下在存在文件夹指示若已
     * 对应DocumentFile获取返回
     * 文件夹存在未时在写入可能否则IOException抛出
     *
     */
    public static DocumentFile getDocumentFile(Context context,
                                               final DocumentFile baseDoc, final Uri uri)
            throws IOException {

        if (uri != null) {
            final String basePathString = UriHelper.getPath(context, baseDoc.getUri());
            final String uriString = UriHelper.getPath(context, uri);
            if (!TextUtils.isEmpty(basePathString)
                    && !TextUtils.isEmpty(uriString)
                    && uriString.startsWith(basePathString)) {

                return getDocumentFile(context, baseDoc,
                        uriString.substring(basePathString.length()));
            }
        }
        return null;
    }
}
