package com.serenegiant.glutils;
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

import android.graphics.SurfaceTexture;
import android.view.Surface;

import androidx.annotation.IntDef;
import androidx.annotation.IntRange;

import java.io.FileNotFoundException;
import java.io.OutputStream;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/**
 * 分配描画接口
 */
public interface IRendererHolder extends IRendererCommon {
    int DEFAULT_CAPTURE_COMPRESSION = 80;

    int OUTPUT_FORMAT_JPEG = 0;    // Bitmap.CompressFormat.JPEG
    int OUTPUT_FORMAT_PNG = 1;    // Bitmap.CompressFormat.PNG
    int OUTPUT_FORMAT_WEBP = 2;    // Bitmap.CompressFormat.WEBP

    @IntDef({OUTPUT_FORMAT_JPEG, OUTPUT_FORMAT_PNG, OUTPUT_FORMAT_WEBP})
    @Retention(RetentionPolicy.SOURCE)
    @interface StillCaptureFormat {
    }

    /**
     * 执行中是否
     *
     */
    boolean isRunning();

    /**
     * 相关全部资源释放。再利用不能
     */
    void release();


    EGLBase.IContext getContext();

    /**
     * 主用的画面接收用于的Surface获取
     *
     */
    Surface getSurface();

    /**
     * 主用的画面接收用于的SurfaceTexture获取
     *
     */
    SurfaceTexture getSurfaceTexture();

    /**
     * 主用的画面接收用于的检查主无效则重新生成请求
     */
    void reset();

    /**
     * 主映像尺寸到尺寸変更要求
     *
     */
    void resize(final int width, final int height)
            throws IllegalStateException;

    /**
     * 分配绘制用的Surface追加
     * 此的方法指定的Surface追加是否会
     * interrupt会阻塞当前线程直到完成。
     *
     * @param id       通常#hashCode使用
     * @param surface, should be one of Surface, SurfaceTexture or SurfaceHolder
     */
    void addSurface(final int id, final Object surface,
                    final boolean isRecordable)
            throws IllegalStateException, IllegalArgumentException;

    /**
     * 分配绘制用的Surface追加
     * 此的方法指定的Surface追加是否会
     * interrupt会阻塞当前线程直到完成。
     *
     * @param id       通常#hashCode使用
     * @param surface, should be one of Surface, SurfaceTexture or SurfaceHolder
     * @param maxFps   0以下则制限不
     */
    void addSurface(final int id, final Object surface,
                    final boolean isRecordable, final int maxFps)
            throws IllegalStateException, IllegalArgumentException;

    /**
     * 分配绘制用的Surface删除
     * 此的方法指定的Surface削除是否会
     * interrupt会阻塞当前线程直到完成。
     *
     */
    void removeSurface(final int id);

    /**
     * 分配绘制用的Surface全部削除
     * 此的方法Surface削除是否会
     * interrupt会阻塞当前线程直到完成。
     */
    void removeSurfaceAll();

    /**
     * 分配描画用的Surface指定的色以塗填满
     *
     */
    void clearSurface(final int id, final int color);

    /**
     * 分配描画用的Surface指定的色以塗填满
     *
     */
    void clearSurfaceAll(final int color);

    /**
     * 模型视图变换矩阵设置
     *
     * @param matrix offset及以后在16要素以上
     */
    void setMvpMatrix(final int id,
                      final int offset, final float[] matrix);

    /**
     * 分配描画用的Surface向的描画有効是否获取
     *
     */
    boolean isEnabled(final int id);

    /**
     * 分配绘制用的Surface用于的绘制的有效、无效切换
     *
     */
    void setEnabled(final int id, final boolean enable);

    /**
     * 强制的在当前的最新的帧绘制请求
     * 分配绘制用Surface全部刷新因而注意
     */
    void requestFrame();

    /**
     * 追加已分配描画用的Surface的数获取
     *
     */
    int getCount();

    /**
     * 静态图拍摄
     * 拍摄完成等待不
     *
     */
    @Deprecated
    void captureStillAsync(final String path)
            throws FileNotFoundException, IllegalStateException;

    /**
     * 静态图拍摄
     * 拍摄完成等待不
     *
     * @param captureCompression JPEG的压缩率, png时無視
     */
    @Deprecated
    void captureStillAsync(final String path,
                           @IntRange(from = 1L, to = 99L) final int captureCompression)
            throws FileNotFoundException, IllegalStateException;

    /**
     * 静态图拍摄
     * 拍摄完成等待
     *
     */
    void captureStill(final String path)
            throws FileNotFoundException, IllegalStateException;

    /**
     * 静态图拍摄
     * 拍摄完成等待
     *
     * @param captureCompression JPEG的压缩率, png时無視
     */
    void captureStill(final String path,
                      @IntRange(from = 1L, to = 99L) final int captureCompression)
            throws FileNotFoundException, IllegalStateException;

    /**
     * 静态图拍摄
     * 拍摄完成等待
     *
     */
    void captureStill(final OutputStream out,
                      @StillCaptureFormat final int stillCaptureFormat,
                      @IntRange(from = 1L, to = 99L) final int captureCompression)
            throws IllegalStateException;
}
