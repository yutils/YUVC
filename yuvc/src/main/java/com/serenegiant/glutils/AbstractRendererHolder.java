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

import static com.serenegiant.glutils.ShaderConst.GL_TEXTURE_EXTERNAL_OES;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.opengl.GLES20;
import android.opengl.GLES30;
import android.opengl.Matrix;
import android.os.Build;
import android.util.Log;
import android.util.SparseArray;
import android.view.Surface;
import android.view.SurfaceHolder;

import androidx.annotation.IntRange;

import com.serenegiant.utils.BuildCheck;

import java.io.BufferedOutputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public abstract class AbstractRendererHolder implements IRendererHolder {
    private static final boolean DEBUG = false;    // FIXME 正式运行时请设为 false
    private static final String TAG = AbstractRendererHolder.class.getSimpleName();
    private static final String RENDERER_THREAD_NAME = "RendererHolder";
    private static final String CAPTURE_THREAD_NAME = "CaptureTask";

    protected static final int REQUEST_DRAW = 1;
    protected static final int REQUEST_UPDATE_SIZE = 2;
    protected static final int REQUEST_ADD_SURFACE = 3;
    protected static final int REQUEST_REMOVE_SURFACE = 4;
    protected static final int REQUEST_REMOVE_SURFACE_ALL = 12;
    protected static final int REQUEST_RECREATE_MASTER_SURFACE = 5;
    protected static final int REQUEST_MIRROR = 6;
    protected static final int REQUEST_ROTATE = 7;
    protected static final int REQUEST_CLEAR = 8;
    protected static final int REQUEST_CLEAR_ALL = 9;
    protected static final int REQUEST_SET_MVP = 10;

    protected final Object mSync = new Object();

    private final RenderHolderCallback mCallback;
    private volatile boolean isRunning;

    private OutputStream mCaptureStream;
    @StillCaptureFormat
    private int mCaptureFormat;
    @IntRange(from = 1L, to = 99L)
    private int mCaptureCompression = DEFAULT_CAPTURE_COMPRESSION;
    protected final RendererTask mRendererTask;

    protected AbstractRendererHolder(final int width, final int height,
                                     final RenderHolderCallback callback) {

        this(width, height,
                3, null, EglTask.EGL_FLAG_RECORDABLE,
                callback);
    }

    protected AbstractRendererHolder(final int width, final int height,
                                     final int maxClientVersion, final EGLBase.IContext sharedContext, final int flags,
                                     final RenderHolderCallback callback) {

        mCallback = callback;
        mRendererTask = createRendererTask(width, height,
                maxClientVersion, sharedContext, flags);
        new Thread(mRendererTask, RENDERER_THREAD_NAME).start();
        if (!mRendererTask.waitReady()) {
            // 初始化在失败时时
            throw new RuntimeException("failed to start renderer thread");
        }
        startCaptureTask();
    }

    //--------------------------------------------------------------------------------
// IRendererHolder的実装
    @Override
    public boolean isRunning() {
        return isRunning;
    }

    /**
     * 相关全部资源释放。再利用不能
     */
    @Override
    public void release() {
//		if (DEBUG) Log.v(TAG, "release：");
        mRendererTask.release();
        synchronized (mSync) {
            isRunning = false;
            mSync.notifyAll();
        }
//		if (DEBUG) Log.v(TAG, "release：finished");
    }


    public EGLBase.IContext getContext() {
        return mRendererTask.getContext();
    }

    /**
     * 主用的画面接收用于的Surface获取
     *
     */
    @Override
    public Surface getSurface() {
        return mRendererTask.getSurface();
    }

    /**
     * 主用的画面接收用于的SurfaceTexture获取
     *
     */
    @Override
    public SurfaceTexture getSurfaceTexture() {
        return mRendererTask.getSurfaceTexture();
    }

    /**
     * 主用的画面接收用于的检查主无效则重新生成请求
     */
    @Override
    public void reset() {
        mRendererTask.checkMasterSurface();
    }

    /**
     * 主映像尺寸到尺寸変更要求
     *
     */
    @Override
    public void resize(final int width, final int height)
            throws IllegalStateException {

        mRendererTask.resize(width, height);
    }

    /**
     * 设置镜像模式
     *
     */
    @Override
    public void setMirror(@MirrorMode final int mirror) {
        mRendererTask.mirror(mirror % MIRROR_NUM);
    }

    /**
     * 現在的镜像模式获取
     *
     */
    @Override
    @MirrorMode
    public int getMirror() {
        return mRendererTask.mirror();
    }

    /**
     * 分配绘制用的Surface追加
     * 此的方法指定的Surface追加是否会
     * interrupt会阻塞当前线程直到完成。
     *
     * @param id 通常Surface#hashCode使用
     */
    @Override
    public void addSurface(final int id,
                           final Object surface, final boolean isRecordable)
            throws IllegalStateException, IllegalArgumentException {

//		if (DEBUG) Log.v(TAG, "addSurface:id=" + id + ",surface=" + surface);
        mRendererTask.addSurface(id, surface);
    }

    /**
     * 分配绘制用的Surface追加
     * 此的方法指定的Surface追加是否会
     * interrupt会阻塞当前线程直到完成。
     *
     * @param id 通常Surface#hashCode使用
     */
    @Override
    public void addSurface(final int id,
                           final Object surface, final boolean isRecordable, final int maxFps)
            throws IllegalStateException, IllegalArgumentException {

//		if (DEBUG) Log.v(TAG, "addSurface:id=" + id + ",surface=" + surface);
        mRendererTask.addSurface(id, surface, maxFps);
    }

    /**
     * 分配绘制用的Surface删除要求。
     * 此的方法指定的Surface削除是否会
     * interrupt会阻塞当前线程直到完成。
     *
     */
    @Override
    public void removeSurface(final int id) {
//		if (DEBUG) Log.v(TAG, "removeSurface:id=" + id);
        mRendererTask.removeSurface(id);
    }

    /**
     * 分配绘制用的Surface全部削除请求
     * 此的方法Surface削除是否会
     * interrupt会阻塞当前线程直到完成。
     */
    @Override
    public void removeSurfaceAll() {
//		if (DEBUG) Log.v(TAG, "removeSurfaceAll:id=" + id);
        mRendererTask.removeSurfaceAll();
    }

    /**
     * 分配描画用的Surface指定的色以塗填满
     *
     */
    @Override
    public void clearSurface(final int id, final int color) {
        mRendererTask.clearSurface(id, color);
    }

    /**
     * 分配描画用的Surface指定的色以塗填满
     *
     */
    public void clearSurfaceAll(final int color) {
        mRendererTask.clearSurfaceAll(color);
    }

    public void setMvpMatrix(final int id,
                             final int offset, final float[] matrix) {
        mRendererTask.setMvpMatrix(id, offset, matrix);
    }

    /**
     * 分配描画用的Surface向的描画有効是否获取
     *
     */
    @Override
    public boolean isEnabled(final int id) {
        return mRendererTask.isEnabled(id);
    }

    /**
     * 分配绘制用的Surface用于的绘制的有效、无效切换
     *
     */
    @Override
    public void setEnabled(final int id, final boolean enable) {
        mRendererTask.setEnabled(id, enable);
    }

    /**
     * 强制的在当前的最新的帧绘制请求
     * 分配绘制用Surface全部刷新因而注意
     */
    @Override
    public void requestFrame() {
        mRendererTask.removeRequest(REQUEST_DRAW);
        mRendererTask.offer(REQUEST_DRAW);
    }

    /**
     * 追加已分配描画用的Surface的数获取
     *
     */
    @Override
    public int getCount() {
        return mRendererTask.getCount();
    }

    /**
     * 静态图拍摄
     * 拍摄完成等待不
     *
     */
    @Deprecated
    @Override
    public void captureStillAsync(final String path)
            throws FileNotFoundException, IllegalStateException {

        if (DEBUG) Log.v(TAG, "captureStillAsync:" + path);

        captureStill(new BufferedOutputStream(new FileOutputStream(path)),
                getCaptureFormat(path), DEFAULT_CAPTURE_COMPRESSION, false);
    }

    /**
     * 静态图拍摄
     * 拍摄完成等待不
     *
     */
    @Deprecated
    @Override
    public void captureStillAsync(final String path,
                                  @IntRange(from = 1L, to = 99L) final int captureCompression)
            throws FileNotFoundException, IllegalStateException {

        if (DEBUG) Log.v(TAG, "captureStillAsync:" + path
                + ",captureCompression=" + captureCompression);

        captureStill(new BufferedOutputStream(new FileOutputStream(path)),
                getCaptureFormat(path), captureCompression, false);
    }

    /**
     * 静态图拍摄
     * 拍摄完成等待
     *
     */
    @Override
    public void captureStill(final String path)
            throws FileNotFoundException, IllegalStateException {

        if (DEBUG) Log.v(TAG, "captureStill:" + path);

        captureStill(new BufferedOutputStream(new FileOutputStream(path)),
                getCaptureFormat(path), DEFAULT_CAPTURE_COMPRESSION, true);
    }

    /**
     * 静态图拍摄
     * 拍摄完成等待
     *
     */
    @Override
    public void captureStill(final String path,
                             @IntRange(from = 1L, to = 99L) final int captureCompression)
            throws FileNotFoundException, IllegalStateException {

        if (DEBUG) Log.v(TAG, "captureStill:" + path
                + ",captureCompression=" + captureCompression);
        captureStill(new BufferedOutputStream(new FileOutputStream(path)),
                getCaptureFormat(path), captureCompression, true);
    }

    /**
     * 静态图拍摄
     * 拍摄完成等待
     *
     */
    @Override
    public void captureStill(final OutputStream out,
                             @StillCaptureFormat final int captureFormat,
                             @IntRange(from = 1L, to = 99L) final int captureCompression)
            throws IllegalStateException {

        captureStill(out, captureFormat, captureCompression, true);
    }

    /**
     * 実際的静态图拍摄要求方法
     *
     * @param needWait 拍摄完成等待等待是否
     */
    private void captureStill(final OutputStream out,
                              @StillCaptureFormat final int captureFormat,
                              @IntRange(from = 1L, to = 99L) final int captureCompression,
                              final boolean needWait) throws IllegalStateException {

        synchronized (mSync) {
            if (!isRunning) {
                throw new IllegalStateException("already released?");
            }
            if (mCaptureStream != null) {
                throw new IllegalStateException("already run still capturing now");
            }
            mCaptureStream = out;
            mCaptureFormat = captureFormat;
            mCaptureCompression = captureCompression;
            mSync.notifyAll();
            if (needWait) {
                // 撮影完了街时
                while (isRunning && (mCaptureStream != null)) {
                    try {
                        if (DEBUG) Log.v(TAG, "静止画撮影待ち");
                        mSync.wait(1000);
                    } catch (final InterruptedException e) {
                        // ignore
                    }
                }
            }
        }
        if (DEBUG) Log.v(TAG, "captureStill:終了");
    }

    /**
     * 路径字符串的扩展名检查并静态图压缩格式获取。
     * jpeg(jpg)/png/webp若均不是IllegalArgumentException抛出
     *
     */
    @StillCaptureFormat
    private static int getCaptureFormat(final String path)
            throws IllegalArgumentException {

        int result;
        final String _path = path.toLowerCase();
        if (path.endsWith(".jpg") || path.endsWith(".jpeg")) {
            result = OUTPUT_FORMAT_JPEG;
        } else if (path.endsWith(".png")) {
            result = OUTPUT_FORMAT_PNG;
        } else if (path.endsWith(".webp")) {
            result = OUTPUT_FORMAT_WEBP;
        } else {
            throw new IllegalArgumentException("unknown compress format(extension)");
        }
        return result;
    }

    /**
     * 静态图压缩格式Bitmap.CompressFormat在変換
     *
     */
    private static Bitmap.CompressFormat getCaptureFormat(
            @StillCaptureFormat final int captureFormat) {

        Bitmap.CompressFormat result = switch (captureFormat) {
            case OUTPUT_FORMAT_JPEG -> Bitmap.CompressFormat.JPEG;
            case OUTPUT_FORMAT_PNG -> Bitmap.CompressFormat.PNG;
            case OUTPUT_FORMAT_WEBP -> Bitmap.CompressFormat.WEBP;
            default -> Bitmap.CompressFormat.JPEG;
        };
        return result;
    }
//--------------------------------------------------------------------------------

    protected abstract RendererTask createRendererTask(final int width, final int height,
                                                       final int maxClientVersion, final EGLBase.IContext sharedContext, final int flags);

    protected void startCaptureTask() {
        new Thread(mCaptureTask, CAPTURE_THREAD_NAME).start();
        synchronized (mSync) {
            if (!isRunning) {
                try {
                    mSync.wait();
                } catch (final InterruptedException e) {
                    // ignore
                }
            }
        }
    }

    protected void notifyCapture() {
//		if (DEBUG) Log.v(TAG, "notifyCapture:");
        synchronized (mCaptureTask) {
            // 到采集任务映像刷新已通知
            mCaptureTask.notify();
        }
    }

    //--------------------------------------------------------------------------------
    protected void callOnCreate(Surface surface) {
        if (mCallback != null) {
            try {
                mCallback.onCreate(surface);
            } catch (final Exception e) {
                Log.w(TAG, e);
            }
        }
    }

    protected void callOnFrameAvailable() {
        if (mCallback != null) {
            try {
                mCallback.onFrameAvailable();
            } catch (final Exception e) {
                Log.w(TAG, e);
            }
        }
    }

    protected void callOnDestroy() {
        if (mCallback != null) {
            try {
                mCallback.onDestroy();
            } catch (final Exception e) {
                Log.w(TAG, e);
            }
        }
    }

    //--------------------------------------------------------------------------------
    protected abstract static class BaseRendererTask extends EglTask {
        private final SparseArray<RendererSurfaceRec> mClients
                = new SparseArray<>();
        private final AbstractRendererHolder mParent;
        private int mVideoWidth, mVideoHeight;
        final float[] mTexMatrix = new float[16];
        int mTexId;
        private SurfaceTexture mMasterTexture;
        private Surface mMasterSurface;
        @MirrorMode
        private int mMirror = MIRROR_NORMAL;
        private final int mRotation = 0;
        private volatile boolean mIsFirstFrameRendered;

        public BaseRendererTask(final AbstractRendererHolder parent,
                                final int width, final int height) {

            this(parent, width, height,
                    3, null, EglTask.EGL_FLAG_RECORDABLE);
        }

        public BaseRendererTask(final AbstractRendererHolder parent,
                                final int width, final int height,
                                final int maxClientVersion,
                                final EGLBase.IContext sharedContext, final int flags) {

            super(maxClientVersion, sharedContext, flags);
            mParent = parent;
            mVideoWidth = width > 0 ? width : 640;
            mVideoHeight = height > 0 ? height : 480;
        }

        /**
         * 工作线程開始時的处理(这里是工作线程上)
         */
        @Override
        protected final void onStart() {
//			if (DEBUG) Log.v(TAG, "onStart:");
            handleReCreateMasterSurface();
            internalOnStart();
            synchronized (mParent.mSync) {
                mParent.isRunning = true;
                mParent.mSync.notifyAll();
            }
//			if (DEBUG) Log.v(TAG, "onStart:finished");
        }

        /**
         * 工作线程終了時的处理(这里仍是工作线程上)
         */
        @Override
        protected void onStop() {
//			if (DEBUG) Log.v(TAG, "onStop");
            synchronized (mParent.mSync) {
                mParent.isRunning = false;
                mParent.mSync.notifyAll();
            }
            makeCurrent();
            internalOnStop();
            handleReleaseMasterSurface();
            handleRemoveAll();
//			if (DEBUG) Log.v(TAG, "onStop:finished");
        }

        @Override
        protected boolean onError(final Exception e) {
//			if (DEBUG) Log.w(TAG, e);
            return false;
        }

        protected abstract void internalOnStart();

        protected abstract void internalOnStop();

        @Override
        protected Object processRequest(final int request,
                                        final int arg1, final int arg2, final Object obj) {

            switch (request) {
                case REQUEST_DRAW:
                    handleDraw();
                    break;
                case REQUEST_UPDATE_SIZE:
                    handleResize(arg1, arg2);
                    break;
                case REQUEST_ADD_SURFACE:
                    handleAddSurface(arg1, obj, arg2);
                    break;
                case REQUEST_REMOVE_SURFACE:
                    handleRemoveSurface(arg1);
                    break;
                case REQUEST_REMOVE_SURFACE_ALL:
                    handleRemoveAll();
                    break;
                case REQUEST_RECREATE_MASTER_SURFACE:
                    handleReCreateMasterSurface();
                    break;
                case REQUEST_MIRROR:
                    handleMirror(arg1);
                    break;
                case REQUEST_ROTATE:
                    handleRotate(arg1, arg2);
                    break;
                case REQUEST_CLEAR:
                    handleClear(arg1, arg2);
                    break;
                case REQUEST_CLEAR_ALL:
                    handleClearAll(arg1);
                    break;
                case REQUEST_SET_MVP:
                    handleSetMvp(arg1, arg2, obj);
                    break;
            }
            return null;
        }

        /**
         * 主映像获取用的Surface获取
         *
         */
        public Surface getSurface() {
//			if (DEBUG) Log.v(TAG, "getSurface:" + mMasterSurface);
            checkMasterSurface();
            return mMasterSurface;
        }

        /**
         * 主画面接收り用的SurfaceTexture获取
         *
         */
        public SurfaceTexture getSurfaceTexture() {
//		if (DEBUG) Log.v(TAG, "getSurfaceTexture:" + mMasterTexture);
            checkMasterSurface();
            return mMasterTexture;
        }

        /**
         * 分配绘制用的Surface追加
         * 此的方法指定的Surface追加是否会
         * interrupt会阻塞当前线程直到完成。
         *
         */
        public void addSurface(final int id, final Object surface)
                throws IllegalStateException, IllegalArgumentException {

            addSurface(id, surface, -1);
        }

        /**
         * 分配绘制用的Surface追加
         * 此的方法指定的Surface追加是否会
         * interrupt会阻塞当前线程直到完成。
         *
         */
        public void addSurface(final int id,
                               final Object surface, final int maxFps)
                throws IllegalStateException, IllegalArgumentException {

            checkFinished();
            if (!((surface instanceof SurfaceTexture)
                    || (surface instanceof Surface)
                    || (surface instanceof SurfaceHolder))) {

                throw new IllegalArgumentException(
                        "Surface should be one of Surface, SurfaceTexture or SurfaceHolder");
            }
            synchronized (mClients) {
                if (mClients.get(id) == null) {
                    while (isRunning()) {
                        if (offer(REQUEST_ADD_SURFACE, id, maxFps, surface)) {
                            try {
                                mClients.wait();
                            } catch (final InterruptedException e) {
                                // ignore
                            }
                            break;
                        } else {
                            // 到队列追加未能时等待
                            try {
                                mClients.wait(5);
                            } catch (final InterruptedException e) {
                                break;
                            }
                        }
                    }
                }
            }
        }

        /**
         * 分配绘制用的Surface删除
         * 此的方法指定的Surface削除是否会
         * interrupt会阻塞当前线程直到完成。
         *
         */
        public void removeSurface(final int id) {
            synchronized (mClients) {
                if (mClients.get(id) != null) {
                    while (isRunning()) {
                        if (offer(REQUEST_REMOVE_SURFACE, id)) {
                            try {
                                mClients.wait();
                            } catch (final InterruptedException e) {
                                // ignore
                            }
                            break;
                        } else {
                            // 到队列追加未能时等待
                            try {
                                mClients.wait(5);
                            } catch (final InterruptedException e) {
                                break;
                            }
                        }
                    }
                }
            }
        }

        /**
         * 分配绘制用的Surface全部删除
         * 此的方法Surface削除是否会
         * interrupt会阻塞当前线程直到完成。
         */
        public void removeSurfaceAll() {
            synchronized (mClients) {
                while (isRunning()) {
                    if (offer(REQUEST_REMOVE_SURFACE_ALL)) {
                        try {
                            mClients.wait();
                        } catch (final InterruptedException e) {
                            // ignore
                        }
                        break;
                    } else {
                        // 到队列追加未能时等待
                        try {
                            mClients.wait(5);
                        } catch (final InterruptedException e) {
                            break;
                        }
                    }
                }
            }
        }

        /**
         * 指定的ID的分配描画用的Surface指定的色以塗填满
         *
         */
        public void clearSurface(final int id, final int color) {
            checkFinished();
            offer(REQUEST_CLEAR, id, color);
        }

        public void clearSurfaceAll(final int color) {
            checkFinished();
            offer(REQUEST_CLEAR_ALL, color);
        }

        public void setMvpMatrix(final int id,
                                 final int offset, final float[] matrix) {
            checkFinished();
            offer(REQUEST_SET_MVP, id, offset, matrix);
        }

        public boolean isEnabled(final int id) {
            synchronized (mClients) {
                final RendererSurfaceRec rec = mClients.get(id);
                return rec != null && rec.isEnabled();
            }
        }

        public void setEnabled(final int id, final boolean enable) {
            synchronized (mClients) {
                final RendererSurfaceRec rec = mClients.get(id);
                if (rec != null) {
                    rec.setEnabled(enable);
                }
            }
        }

        /**
         * 分配描画用的Surface的数获取
         *
         */
        public int getCount() {
            synchronized (mClients) {
                return mClients.size();
            }
        }

        /**
         * 调整大小
         *
         */
        public void resize(final int width, final int height)
                throws IllegalStateException {

            checkFinished();
            if (((width > 0) && (height > 0))
                    && ((mVideoWidth != width) || (mVideoHeight != height))) {

                offer(REQUEST_UPDATE_SIZE, width, height);
            }
        }

        protected int width() {
            return mVideoWidth;
        }

        protected int height() {
            return mVideoHeight;
        }

        public void mirror(final int mirror) {
            checkFinished();
            if (mMirror != mirror) {
                offer(REQUEST_MIRROR, mirror);
            }
        }

        @MirrorMode
        public int mirror() {
            return mMirror;
        }

        /**
         * 分配绘制用的主Surface有效是否检查无效则重新生成
         */
        public void checkMasterSurface() {
            checkFinished();
            if ((mMasterSurface == null) || (!mMasterSurface.isValid())) {
                Log.d(TAG, "checkMasterSurface:invalid master surface");
                offerAndWait(REQUEST_RECREATE_MASTER_SURFACE, 0, 0, null);
            }
        }

        protected void checkFinished() throws IllegalStateException {
            if (isFinished()) {
                throw new IllegalStateException("already finished");
            }
        }

        protected AbstractRendererHolder getParent() {
            return mParent;
        }

//================================================================================
// 工作线程上以的处理
//================================================================================

        /**
         * 実際的描画处理
         */
        protected void handleDraw() {
            if ((mMasterSurface == null) || (!mMasterSurface.isValid())) {
                Log.e(TAG, "checkMasterSurface:invalid master surface");
                offer(REQUEST_RECREATE_MASTER_SURFACE);
                return;
            }
            if (mIsFirstFrameRendered) {
                try {
                    makeCurrent();
                    handleUpdateTexture();
                } catch (final Exception e) {
                    Log.e(TAG, "draw:thread id =" + Thread.currentThread().getId(), e);
                    offer(REQUEST_RECREATE_MASTER_SURFACE);
                    return;
                }
                mParent.notifyCapture();
                preprocess();
                handleDrawClients();
                mParent.callOnFrameAvailable();
            }
            makeCurrent();
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            GLES20.glFlush();
        }

        protected void handleUpdateTexture() {
            mMasterTexture.updateTexImage();
            mMasterTexture.getTransformMatrix(mTexMatrix);
        }

        protected abstract void preprocess();

        /**
         * 各Surface向绘制
         */
        protected void handleDrawClients() {
            synchronized (mClients) {
                final int n = mClients.size();
                RendererSurfaceRec client;
                for (int i = n - 1; i >= 0; i--) {
                    client = mClients.valueAt(i);
                    if ((client != null) && client.canDraw()) {
                        try {
                            onDrawClient(client, mTexId, mTexMatrix);
                        } catch (final Exception e) {
                            // removeSurface调用是否未暴露removeSurface调用前在销毁已变成
                            mClients.removeAt(i);
                            client.release();
                        }
                    }
                }
            }
        }

        /**
         * Surface1つ的绘制处理
         *
         */
        protected abstract void onDrawClient(
                final RendererSurfaceRec client,
                final int texId, final float[] texMatrix);

        /**
         * 指定的ID的分配绘制先Surface添加
         *
         */
        protected void handleAddSurface(final int id,
                                        final Object surface, final int maxFps) {

//			if (DEBUG) Log.v(TAG, "handleAddSurface:id=" + id);
            checkSurface();
            synchronized (mClients) {
                RendererSurfaceRec client = mClients.get(id);
                if (client == null) {
                    try {
                        client = RendererSurfaceRec.newInstance(getEgl(), surface, maxFps);
                        setMirror(client, mMirror);
                        mClients.append(id, client);
                    } catch (final Exception e) {
                        Log.w(TAG, "invalid surface: surface=" + surface, e);
                    }
                } else {
                    Log.w(TAG, "surface is already added: id=" + id);
                }
                mClients.notifyAll();
            }
        }

        /**
         * 指定的ID的分配绘制先Surface销毁
         *
         */
        protected void handleRemoveSurface(final int id) {
            //			if (DEBUG) Log.v(TAG, "handleRemoveSurface:id=" + id);
            synchronized (mClients) {
                final RendererSurfaceRec client = mClients.get(id);
                if (client != null) {
                    mClients.remove(id);
                    if (client.isValid()) {
                        client.clear(0);    // XXX 黒以塗填满, 色指定使其能够?
                    }
                    client.release();
                }
                checkSurface();
                mClients.notifyAll();
            }
        }

        /**
         * 念的為在分配绘制先的Surface全部销毁
         */
        protected void handleRemoveAll() {
            //			if (DEBUG) Log.v(TAG, "handleRemoveAll:");
            synchronized (mClients) {
                final int n = mClients.size();
                RendererSurfaceRec client;
                for (int i = 0; i < n; i++) {
                    client = mClients.valueAt(i);
                    if (client != null) {
                        if (client.isValid()) {
                            client.clear(0);    // XXX 黒以塗填满, 色指定使其能够?
                        }
                        client.release();
                    }
                }
                mClients.clear();
                mClients.notifyAll();
            }
            //			if (DEBUG) Log.v(TAG, "handleRemoveAll:finished");
        }

        /**
         * 分配绘制先的Surface有效是否检查无效的删除
         */
        protected void checkSurface() {
            //			if (DEBUG) Log.v(TAG, "checkSurface");
            synchronized (mClients) {
                final int n = mClients.size();
                for (int i = 0; i < n; i++) {
                    final RendererSurfaceRec client = mClients.valueAt(i);
                    if ((client != null) && !client.isValid()) {
                        final int id = mClients.keyAt(i);
                        //						if (DEBUG) Log.i(TAG, "checkSurface:found invalid surface:id=" + id);
                        mClients.valueAt(i).release();
                        mClients.remove(id);
                    }
                }
            }
            //			if (DEBUG) Log.v(TAG, "checkSurface:finished");
        }

        /**
         * 指定的ID的分配描画用Surface指定的色以塗填满
         *
         */
        protected void handleClear(final int id, final int color) {
            synchronized (mClients) {
                final RendererSurfaceRec client = mClients.get(id);
                if ((client != null) && client.isValid()) {
                    client.clear(color);
                }
            }
        }

        /**
         * 分配绘制用Surface全部指定的色以塗填满
         *
         */
        protected void handleClearAll(final int color) {
            synchronized (mClients) {
                final int n = mClients.size();
                for (int i = 0; i < n; i++) {
                    final RendererSurfaceRec client = mClients.valueAt(i);
                    if ((client != null) && client.isValid()) {
                        client.clear(color);
                    }
                }
            }
        }

        /**
         * 模型视图变换矩阵適用
         *
         */
        protected void handleSetMvp(final int id,
                                    final int offset, final Object mvp) {

            if ((mvp instanceof float[] array) && (array.length >= 16 + offset)) {
                synchronized (mClients) {
                    final RendererSurfaceRec client = mClients.get(id);
                    if ((client != null) && client.isValid()) {
                        System.arraycopy(array, offset, client.mMvpMatrix, 0, 16);
                    }
                }
            }
        }

        /**
         * 主Surface重新生成
         */
        @SuppressLint("NewApi")
        protected void handleReCreateMasterSurface() {
            makeCurrent();
            handleReleaseMasterSurface();
            makeCurrent();
            mTexId = GLHelper.initTex(GL_TEXTURE_EXTERNAL_OES, GLES20.GL_NEAREST);
            mMasterTexture = new SurfaceTexture(mTexId);
            mMasterSurface = new Surface(mMasterTexture);
            if (BuildCheck.isAndroid4_1()) {
                mMasterTexture.setDefaultBufferSize(mVideoWidth, mVideoHeight);
            }
            mMasterTexture.setOnFrameAvailableListener(mOnFrameAvailableListener);
            mParent.callOnCreate(mMasterSurface);
        }

        /**
         * 主Surface销毁
         */
        protected void handleReleaseMasterSurface() {
            if (mMasterSurface != null) {
                try {
                    mMasterSurface.release();
                } catch (final Exception e) {
                    Log.w(TAG, e);
                }
                mMasterSurface = null;
                mParent.callOnDestroy();
            }
            if (mMasterTexture != null) {
                try {
                    mMasterTexture.release();
                } catch (final Exception e) {
                    Log.w(TAG, e);
                }
                mMasterTexture = null;
            }
            if (mTexId != 0) {
                GLHelper.deleteTex(mTexId);
                mTexId = 0;
            }
        }

        /**
         * 主映像调整尺寸
         *
         */
        @SuppressLint("NewApi")
        protected void handleResize(final int width, final int height) {
//			if (DEBUG) Log.v(TAG, String.format("handleResize:(%d,%d)", width, height));
            mVideoWidth = width;
            mVideoHeight = height;
            if (BuildCheck.isAndroid4_1()) {
                mMasterTexture.setDefaultBufferSize(mVideoWidth, mVideoHeight);
            }
        }

        /**
         * 设置镜像模式
         *
         */
        protected void handleMirror(final int mirror) {
            mMirror = mirror;
            synchronized (mClients) {
                final int n = mClients.size();
                for (int i = 0; i < n; i++) {
                    final RendererSurfaceRec client = mClients.valueAt(i);
                    if (client != null) {
                        setMirror(client, mirror);
                    }
                }
            }
        }

        /**
         * handleMirror内部实现
         *
         */
        protected void setMirror(final RendererSurfaceRec client, final int mirror) {
            RendererHolder.setMirror(client.mMvpMatrix, mirror);
        }

        protected void handleRotate(final int id, final int degree) {
            // FIXME 未実装
        }

        /**
         * TextureSurface以画面接收った際的回调监听器
         */
        protected final SurfaceTexture.OnFrameAvailableListener
                mOnFrameAvailableListener = new SurfaceTexture.OnFrameAvailableListener() {

            @Override
            public void onFrameAvailable(final SurfaceTexture surfaceTexture) {
                removeRequest(REQUEST_DRAW);
                mIsFirstFrameRendered = true;
                offer(REQUEST_DRAW);
            }
        };

    }

    /**
     * 工作线程上以OpenGL|ES使用主画面分配绘制用于的内部类
     */
    protected abstract static class RendererTask extends BaseRendererTask {

        protected GLDrawer2D mDrawer;

        public RendererTask(final AbstractRendererHolder parent,
                            final int width, final int height) {

            super(parent, width, height);
        }

        public RendererTask(final AbstractRendererHolder parent,
                            final int width, final int height,
                            final int maxClientVersion,
                            final EGLBase.IContext sharedContext, final int flags) {

            super(parent, width, height, maxClientVersion, sharedContext, flags);
        }

        @Override
        protected void internalOnStart() {
            mDrawer = new GLDrawer2D(true);
        }

        @Override
        protected void internalOnStop() {
            if (mDrawer != null) {
                mDrawer.release();
                mDrawer = null;
            }
        }

        @Override
        protected void preprocess() {
        }

        @Override
        protected void onDrawClient(final RendererSurfaceRec client,
                                    final int texId, final float[] texMatrix) {

            client.draw(mDrawer, texId, texMatrix);
        }
    }

//--------------------------------------------------------------------------------

    protected void setupCaptureDrawer(final GLDrawer2D drawer) {
    }

    /**
     * 静止画非同期以采集用于的Runnable
     */
    private final Runnable mCaptureTask = new Runnable() {
        EGLBase eglBase;
        EGLBase.IEglSurface captureSurface;
        GLDrawer2D drawer;
        final float[] mMvpMatrix = new float[16];

        @Override
        public void run() {
//			if (DEBUG) Log.v(TAG, "captureTask start");
            synchronized (mSync) {
                // 描画线程执行直到待機
                while (!isRunning && !mRendererTask.isFinished()) {
                    try {
                        mSync.wait(1000);
                    } catch (final InterruptedException e) {
                        break;
                    }
                }
            }
            if (isRunning) {
                init();
                try {
                    if ((eglBase.getGlVersion() > 2) && (BuildCheck.isAndroid4_3())) {
                        captureLoopGLES3();
                    } else {
                        captureLoopGLES2();
                    }
                } catch (final Exception e) {
                    Log.w(TAG, e);
                } finally {
                    // 释放资源
                    release();
                }
            }
//			if (DEBUG) Log.v(TAG, "captureTask finished");
        }

        private void init() {
            eglBase = EGLBase.createFrom(3,
                    mRendererTask.getContext(), false, 0, false);
            captureSurface = eglBase.createOffscreen(
                    mRendererTask.width(), mRendererTask.height());
            Matrix.setIdentityM(mMvpMatrix, 0);
            drawer = new GLDrawer2D(true);
            setupCaptureDrawer(drawer);
        }

        private void captureLoopGLES2() {
            int width = -1, height = -1;
            ByteBuffer buf = null;
            int captureCompression = DEFAULT_CAPTURE_COMPRESSION;
//			if (DEBUG) Log.v(TAG, "captureTask loop");
            while (isRunning) {
                synchronized (mSync) {
                    if (mCaptureStream == null) {
                        try {
                            mSync.wait();
                        } catch (final InterruptedException e) {
                            break;
                        }
                        if (mCaptureStream != null) {
//							if (DEBUG) Log.i(TAG, "静态图拍摄要求接收った");
                            captureCompression = mCaptureCompression;
                            if ((captureCompression <= 0) || (captureCompression >= 100)) {
                                captureCompression = 90;
                            }
                        } else {
                            // 唤醒但已mCaptureStreamnull曾是た
                            continue;
                        }
                    }
                    if (DEBUG) Log.v(TAG, "#captureLoopGLES2:start capture");
                    if ((buf == null)
                            || (width != mRendererTask.width())
                            || (height != mRendererTask.height())) {

                        width = mRendererTask.width();
                        height = mRendererTask.height();
                        buf = ByteBuffer.allocateDirect(width * height * 4);
                        buf.order(ByteOrder.LITTLE_ENDIAN);
                        if (captureSurface != null) {
                            captureSurface.release();
                            captureSurface = null;
                        }
                        captureSurface = eglBase.createOffscreen(width, height);
                    }
                    if (isRunning && (width > 0) && (height > 0)) {
                        setMirror(mMvpMatrix, mRendererTask.mirror());
                        mMvpMatrix[5] *= -1.0f;    // flip up-side down
                        drawer.setMvpMatrix(mMvpMatrix, 0);
                        captureSurface.makeCurrent();
                        drawer.draw(mRendererTask.mTexId, mRendererTask.mTexMatrix, 0);
                        captureSurface.swap();
                        buf.clear();
                        GLES20.glReadPixels(0, 0, width, height,
                                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf);
//				        if (DEBUG) Log.v(TAG, "save pixels to file:" + captureFile);
                        final Bitmap.CompressFormat compressFormat
                                = getCaptureFormat(mCaptureFormat);
                        try {
                            try {
                                final Bitmap bmp = Bitmap.createBitmap(
                                        width, height, Bitmap.Config.ARGB_8888);
                                buf.clear();
                                bmp.copyPixelsFromBuffer(buf);
                                bmp.compress(compressFormat, captureCompression, mCaptureStream);
                                bmp.recycle();
                                mCaptureStream.flush();
                            } finally {
                                mCaptureStream.close();
                            }
                        } catch (final IOException e) {
                            Log.w(TAG, "failed to save file", e);
                        }
                    } else if (isRunning) {
                        Log.w(TAG, "#captureLoopGLES3:unexpectedly width/height is zero");
                    }
                    if (DEBUG) Log.i(TAG, "#captureLoopGLES2:静止画撮影終了");
                    mCaptureStream = null;
                    mSync.notifyAll();
                }    // end of synchronized (mSync)
            }    // end of for (; isRunning ;)
            synchronized (mSync) {
                mSync.notifyAll();
            }
        }

        @androidx.annotation.RequiresApi(Build.VERSION_CODES.JELLY_BEAN_MR2)
        private void captureLoopGLES3() {
            int width = -1, height = -1;
            ByteBuffer buf = null;
            int captureCompression = 90;
//			if (DEBUG) Log.v(TAG, "captureTask loop");
            while (isRunning) {
                synchronized (mSync) {
                    if (mCaptureStream == null) {
                        try {
                            mSync.wait();
                        } catch (final InterruptedException e) {
                            break;
                        }
                        if (mCaptureStream != null) {
//							if (DEBUG) Log.i(TAG, "静态图拍摄要求接收った");
                            captureCompression = mCaptureCompression;
                            if ((captureCompression <= 0) || (captureCompression >= 100)) {
                                captureCompression = 90;
                            }
                        } else {
                            // 唤醒但已mCaptureStreamnull曾是た
                            continue;
                        }
                    }
                    if (DEBUG) Log.v(TAG, "#captureLoopGLES3:start capture");
                    if ((buf == null)
                            || (width != mRendererTask.width())
                            || (height != mRendererTask.height())) {

                        width = mRendererTask.width();
                        height = mRendererTask.height();
                        buf = ByteBuffer.allocateDirect(width * height * 4);
                        buf.order(ByteOrder.LITTLE_ENDIAN);
                        if (captureSurface != null) {
                            captureSurface.release();
                            captureSurface = null;
                        }
                        captureSurface = eglBase.createOffscreen(width, height);
                    }
                    if (isRunning && (width > 0) && (height > 0)) {
                        setMirror(mMvpMatrix, mRendererTask.mirror());
                        mMvpMatrix[5] *= -1.0f;    // flip up-side down
                        drawer.setMvpMatrix(mMvpMatrix, 0);
                        captureSurface.makeCurrent();
                        drawer.draw(mRendererTask.mTexId, mRendererTask.mTexMatrix, 0);
                        captureSurface.swap();
                        buf.clear();
                        // FIXME 此GL|ES3的PBO与glMapBufferRange/glUnmapBuffer使以便変更
                        GLES30.glReadPixels(0, 0, width, height,
                                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf);
//				        if (DEBUG) Log.v(TAG, "save pixels to file:" + captureFile);
                        final Bitmap.CompressFormat compressFormat
                                = getCaptureFormat(mCaptureFormat);
                        try {
                            try {
                                final Bitmap bmp = Bitmap.createBitmap(
                                        width, height, Bitmap.Config.ARGB_8888);
                                buf.clear();
                                bmp.copyPixelsFromBuffer(buf);
                                bmp.compress(compressFormat, captureCompression, mCaptureStream);
                                bmp.recycle();
                                mCaptureStream.flush();
                            } finally {
                                mCaptureStream.close();
                            }
                        } catch (final IOException e) {
                            Log.w(TAG, "failed to save file", e);
                        }
                    } else if (isRunning) {
                        Log.w(TAG, "#captureLoopGLES3:unexpectedly width/height is zero");
                    }
                    if (DEBUG) Log.i(TAG, "#captureLoopGLES3:静止画撮影終了");
                    mCaptureStream = null;
                    mSync.notifyAll();
                }    // end of synchronized (mSync)
            }    // end of for (; isRunning ;)
            synchronized (mSync) {
                mSync.notifyAll();
            }
        }

        private void release() {
            if (captureSurface != null) {
                captureSurface.makeCurrent();
                captureSurface.release();
                captureSurface = null;
            }
            if (drawer != null) {
                drawer.release();
                drawer = null;
            }
            if (eglBase != null) {
                eglBase.release();
                eglBase = null;
            }
        }
    };

    //================================================================================
    protected static void setMirror(final float[] mvp, final int mirror) {
        switch (mirror) {
            case MIRROR_NORMAL:
                mvp[0] = Math.abs(mvp[0]);
                mvp[5] = Math.abs(mvp[5]);
                break;
            case MIRROR_HORIZONTAL:
                mvp[0] = -Math.abs(mvp[0]);    // flip left-right
                mvp[5] = Math.abs(mvp[5]);
                break;
            case MIRROR_VERTICAL:
                mvp[0] = Math.abs(mvp[0]);
                mvp[5] = -Math.abs(mvp[5]);    // flip up-side down
                break;
            case MIRROR_BOTH:
                mvp[0] = -Math.abs(mvp[0]);    // flip left-right
                mvp[5] = -Math.abs(mvp[5]);    // flip up-side down
                break;
        }
    }

    /**
     * 当前的模型视图变换矩阵xy平面以指定的角度旋转させ
     *
     */
    protected static void rotate(final float[] mvp, final int degrees) {
        if ((degrees % 180) != 0) {
            Matrix.rotateM(mvp, 0, degrees, 0.0f, 0.0f, 1.0f);
        }
    }

    /**
     * 模型视图变换矩阵在xy平面以指定的角度旋转させた旋转矩阵设置
     *
     */
    protected static void setRotation(final float[] mvp, final int degrees) {
        Matrix.setIdentityM(mvp, 0);
        if ((degrees % 180) != 0) {
            Matrix.rotateM(mvp, 0, degrees, 0.0f, 0.0f, 1.0f);
        }
    }
}
