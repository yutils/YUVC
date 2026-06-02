package com.serenegiant.glutils;
/*
 * libcommon
 * utility/helper classes for myself
 *
 * Copyright (c) 2014-2018 saki t_saki@serenegiant.com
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
 * 分配描画インターフェース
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
     * 実行中かどうか
     *
     */
    boolean isRunning();

    /**
     * 関係するすべてのリソースを開放する。再利用できない
     */
    void release();


    EGLBase.IContext getContext();

    /**
     * マスター用の映像を受け取るためのSurfaceを取得
     *
     */
    Surface getSurface();

    /**
     * マスター用の映像を受け取るためのSurfaceTextureを取得
     *
     */
    SurfaceTexture getSurfaceTexture();

    /**
     * マスター用の映像を受け取るためのマスターをチェックして無効なら再生成要求する
     */
    void reset();

    /**
     * マスター映像サイズをサイズ変更要求
     *
     */
    void resize(final int width, final int height)
            throws IllegalStateException;

    /**
     * 分配描画用のSurfaceを追加
     * このメソッドは指定したSurfaceが追加されるか
     * interruptされるまでカレントスレッドをブロックする。
     *
     * @param id       普通は#hashCodeを使う
     * @param surface, should be one of Surface, SurfaceTexture or SurfaceHolder
     */
    void addSurface(final int id, final Object surface,
                    final boolean isRecordable)
            throws IllegalStateException, IllegalArgumentException;

    /**
     * 分配描画用のSurfaceを追加
     * このメソッドは指定したSurfaceが追加されるか
     * interruptされるまでカレントスレッドをブロックする。
     *
     * @param id       普通は#hashCodeを使う
     * @param surface, should be one of Surface, SurfaceTexture or SurfaceHolder
     * @param maxFps   0以下なら制限しない
     */
    void addSurface(final int id, final Object surface,
                    final boolean isRecordable, final int maxFps)
            throws IllegalStateException, IllegalArgumentException;

    /**
     * 分配描画用のSurfaceを削除
     * このメソッドは指定したSurfaceが削除されるか
     * interruptされるまでカレントスレッドをブロックする。
     *
     */
    void removeSurface(final int id);

    /**
     * 分配描画用のSurfaceを全て削除
     * このメソッドはSurfaceが削除されるか
     * interruptされるまでカレントスレッドをブロックする。
     */
    void removeSurfaceAll();

    /**
     * 分配描画用のSurfaceを指定した色で塗りつぶす
     *
     */
    void clearSurface(final int id, final int color);

    /**
     * 分配描画用のSurfaceを指定した色で塗りつぶす
     *
     */
    void clearSurfaceAll(final int color);

    /**
     * モデルビュー変換行列をセット
     *
     * @param matrix offset以降に16要素以上
     */
    void setMvpMatrix(final int id,
                      final int offset, final float[] matrix);

    /**
     * 分配描画用のSurfaceへの描画が有効かどうかを取得
     *
     */
    boolean isEnabled(final int id);

    /**
     * 分配描画用のSurfaceへの描画の有効・無効を切替
     *
     */
    void setEnabled(final int id, final boolean enable);

    /**
     * 強制的に現在の最新のフレームを描画要求する
     * 分配描画用Surface全てが更新されるので注意
     */
    void requestFrame();

    /**
     * 追加されている分配描画用のSurfaceの数を取得
     *
     */
    int getCount();

    /**
     * 静止画を撮影する
     * 撮影完了を待機しない
     *
     */
    @Deprecated
    void captureStillAsync(final String path)
            throws FileNotFoundException, IllegalStateException;

    /**
     * 静止画を撮影する
     * 撮影完了を待機しない
     *
     * @param captureCompression JPEGの圧縮率, pngの時は無視
     */
    @Deprecated
    void captureStillAsync(final String path,
                           @IntRange(from = 1L, to = 99L) final int captureCompression)
            throws FileNotFoundException, IllegalStateException;

    /**
     * 静止画を撮影する
     * 撮影完了を待機する
     *
     */
    void captureStill(final String path)
            throws FileNotFoundException, IllegalStateException;

    /**
     * 静止画を撮影する
     * 撮影完了を待機する
     *
     * @param captureCompression JPEGの圧縮率, pngの時は無視
     */
    void captureStill(final String path,
                      @IntRange(from = 1L, to = 99L) final int captureCompression)
            throws FileNotFoundException, IllegalStateException;

    /**
     * 静止画を撮影する
     * 撮影完了を待機する
     *
     */
    void captureStill(final OutputStream out,
                      @StillCaptureFormat final int stillCaptureFormat,
                      @IntRange(from = 1L, to = 99L) final int captureCompression)
            throws IllegalStateException;
}
