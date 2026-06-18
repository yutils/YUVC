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

import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.opengl.GLES10;
import android.opengl.GLES20;
import android.util.Log;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import com.serenegiant.utils.BuildCheck;

import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLContext;
import javax.microedition.khronos.egl.EGLDisplay;
import javax.microedition.khronos.egl.EGLSurface;

/**
 * EGL渲染上下文生成＆使用用于的辅助类
 */
/*package*/ class EGLBase10 extends EGLBase {
    //	private static final boolean DEBUG = false;	// FIXME set false on release
    private static final String TAG = "EGLBase10";

    private EGL10 mEgl = null;
    private EGLDisplay mEglDisplay = null;
    private Config mEglConfig = null;
    private int mGlVersion = 2;

    private static final Context EGL_NO_CONTEXT = new Context(EGL10.EGL_NO_CONTEXT);
    private Context mContext = EGL_NO_CONTEXT;

    /**
     * EGL渲染上下文的持有类
     */
    public static class Context extends IContext {
        public final EGLContext eglContext;

        private Context(final EGLContext context) {
            eglContext = context;
        }

        @Override
        public long getNativeHandle() {
            return 0L;
        }

        @Override
        public Object getEGLContext() {
            return eglContext;
        }
    }

    public static class Config extends IConfig {
        public final EGLConfig eglConfig;

        private Config(final EGLConfig eglConfig) {
            this.eglConfig = eglConfig;
        }
    }

    /**
     * Android4.1.2だ与Surface使不能。
     * SurfaceTexture/SurfaceHolder情况下内部以Surface生成使正在在也无论。
     * SurfaceHolder是接口SurfaceHolder継承时虚拟类生成吞掉
     */
    public static class MySurfaceHolder implements SurfaceHolder {
        private final Surface surface;

        public MySurfaceHolder(final Surface surface) {
            this.surface = surface;
        }

        @Override
        public Surface getSurface() {
            return surface;
        }

        // 此处比下怎样都行
        @Override
        public void addCallback(final Callback callback) {
        }

        @Override
        public void removeCallback(final Callback callback) {
        }

        @Override
        public boolean isCreating() {
            return false;
        }

        @Override
        public void setType(final int type) {
        }

        @Override
        public void setFixedSize(final int width, final int height) {
        }

        @Override
        public void setSizeFromLayout() {
        }

        @Override
        public void setFormat(final int format) {
        }

        @Override
        public void setKeepScreenOn(final boolean screenOn) {
        }

        @Override
        public Canvas lockCanvas() {
            return null;
        }

        @Override
        public Canvas lockCanvas(final Rect dirty) {
            return null;
        }

        @Override
        public void unlockCanvasAndPost(final Canvas canvas) {
        }

        @Override
        public Rect getSurfaceFrame() {
            return null;
        }
    }

    /**
     * EGL渲染上下文紐付绘制对象
     */
    public static class EglSurface implements IEglSurface {
        private final EGLBase10 mEglBase;
        private EGLSurface mEglSurface = EGL10.EGL_NO_SURFACE;

        /**
         * Surface(Surface/SurfaceTexture/SurfaceHolder)在相关付被EglSurface
         *
         */
        private EglSurface(final EGLBase10 eglBase, final Object surface)
                throws IllegalArgumentException {

//			if (DEBUG) Log.v(TAG, "EglSurface:");
            mEglBase = eglBase;
            if ((surface instanceof Surface) && !BuildCheck.isAndroid4_2()) {
                // Android4.1.2だ与Surface使不能。
                // SurfaceTexture/SurfaceHolder情况下内部以
                // Surface生成使正在在也无论。
                // SurfaceHolder是接口SurfaceHolder
                // 継承时虚拟类生成吞掉
                mEglSurface = mEglBase.createWindowSurface(
                        new MySurfaceHolder((Surface) surface));
            } else if ((surface instanceof Surface)
                    || (surface instanceof SurfaceHolder)
                    || (surface instanceof SurfaceTexture)
                    || (surface instanceof SurfaceView)) {
                mEglSurface = mEglBase.createWindowSurface(surface);
            } else {
                throw new IllegalArgumentException("unsupported surface");
            }
        }

        /**
         * 指定的大小具有个离屏EglSurface(PBuffer)
         *
         */
        private EglSurface(final EGLBase10 eglBase, final int width, final int height) {
//			if (DEBUG) Log.v(TAG, "EglSurface:");
            mEglBase = eglBase;
            if ((width <= 0) || (height <= 0)) {
                mEglSurface = mEglBase.createOffscreenSurface(1, 1);
            } else {
                mEglSurface = mEglBase.createOffscreenSurface(width, height);
            }
        }

        /**
         * 指定的EGLSurface当前绘制Surface在設定
         * Surface全面在绘制能够Viewport也変更所以必要若swap后在変更做
         */
        @Override
        public void makeCurrent() {
            mEglBase.makeCurrent(mEglSurface);
            if (mEglBase.getGlVersion() >= 2) {
                GLES20.glViewport(0, 0,
                        mEglBase.getSurfaceWidth(mEglSurface), mEglBase.getSurfaceHeight(mEglSurface));
            } else {
                GLES10.glViewport(0, 0,
                        mEglBase.getSurfaceWidth(mEglSurface), mEglBase.getSurfaceHeight(mEglSurface));
            }
        }

        /**
         * 绘制结束并启用双缓冲切换
         */
        @Override
        public void swap() {
            mEglBase.swap(mEglSurface);
        }

        @Override
        public void swap(final long presentationTimeNs) {
            mEglBase.swap(mEglSurface, presentationTimeNs);
        }

        @Override
        public IContext getContext() {
            return mEglBase.getContext();
        }

        /**
         * EGLSurface有効是否获取
         *
         */
        @Override
        public boolean isValid() {
            return (mEglSurface != null)
                    && (mEglSurface != EGL10.EGL_NO_SURFACE)
                    && (mEglBase.getSurfaceWidth(mEglSurface) > 0)
                    && (mEglBase.getSurfaceHeight(mEglSurface) > 0);
        }

        /**
         * 破棄処理
         */
        @Override
        public void release() {
//			if (DEBUG) Log.v(TAG, "EglSurface:release：");
            mEglBase.makeDefault();
            mEglBase.destroyWindowSurface(mEglSurface);
            mEglSurface = EGL10.EGL_NO_SURFACE;
        }
    }

    /**
     * 构造函数
     *
     * @param sharedContext 共享上下文使用时在指定
     * @param isRecordable  true MediaCodec等的録画用Surface使用时在、
     *                      EGL_RECORDABLE_ANDROID带标志以配置
     */
    public EGLBase10(final int maxClientVersion,
                     final Context sharedContext, final boolean withDepthBuffer,
                     final int stencilBits, final boolean isRecordable) {

//		if (DEBUG) Log.v(TAG, "Constructor:");
        init(maxClientVersion, sharedContext, withDepthBuffer, stencilBits, isRecordable);
    }

    /**
     * 相关资源销毁
     */
    @Override
    public void release() {
//		if (DEBUG) Log.v(TAG, "release：");
        destroyContext();
        mContext = EGL_NO_CONTEXT;
        if (mEgl == null) return;
        mEgl.eglMakeCurrent(mEglDisplay,
                EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT);
//		mEgl.eglReleaseThread();	// XXX 此入与挂起机型あ
        mEgl.eglTerminate(mEglDisplay);
        mEglDisplay = null;
        mEglConfig = null;
        mEgl = null;
    }

    /**
     * 指定的Surface从EglSurface生成
     * 生成时EglSurfacemakeCurrent时状態以戻
     *
     * @param nativeWindow Surface/SurfaceTexture/SurfaceHolder
     */
    @Override
    public EglSurface createFromSurface(final Object nativeWindow) {
//		if (DEBUG) Log.v(TAG, "createFromSurface:");
        final EglSurface eglSurface = new EglSurface(this, nativeWindow);
        eglSurface.makeCurrent();
        return eglSurface;
    }

    /**
     * 指定的大尺寸的离屏EglSurface生成
     * 生成时EglSurfacemakeCurrent时状态以戻
     *
     * @param width PBuffer离屏的尺寸(0以下不行)
     */
    @Override
    public EglSurface createOffscreen(final int width, final int height) {
//		if (DEBUG) Log.v(TAG, "createOffscreen:");
        final EglSurface eglSurface = new EglSurface(this, width, height);
        eglSurface.makeCurrent();
        return eglSurface;
    }

    /**
     * EGL渲染上下文获取
     * 此的EGLBase实例使っ生成时EglSurfacemakeCurrent时状态以
     * eglGetCurrentContext调用的与一緒
     *
     */
    @Override
    public Context getContext() {
        return mContext;
    }

    /**
     * EGL配置获取
     *
     */
    @Override
    public Config getConfig() {
        return mEglConfig;
    }

    /**
     * EGL渲染上下文与线程的紐付解除
     */
    @Override
    public void makeDefault() {
//		if (DEBUG) Log.v(TAG, "makeDefault:");
        if (!mEgl.eglMakeCurrent(mEglDisplay,
                EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT)) {

            Log.w(TAG, "makeDefault:eglMakeCurrent:err=" + mEgl.eglGetError());
        }
    }

    /**
     * eglWaitGL与eglWaitNative调用
     * <p>
     * eglWaitGL: 命令队列内的全部命令転送, GLES20.glFinish()与同様的効果
     * eglWaitNative: GPU側的绘制处理終了直到执行阻塞
     */
    @Override
    public void sync() {
        mEgl.eglWaitGL();    // GLES20.glFinish()与同様的効果
        mEgl.eglWaitNative(EGL10.EGL_CORE_NATIVE_ENGINE, null);
    }

    /**
     * GLES在字符串查询
     *
     */
    @Override
    public String queryString(final int what) {
        return mEgl.eglQueryString(mEglDisplay, what);
    }

    /**
     * GLES版本获取
     *
     * @return 1, 2或3
     */
    @Override
    public int getGlVersion() {
        return mGlVersion;
    }

    /**
     * 初始化内部实现
     *
     */
    private void init(final int maxClientVersion,
                      Context sharedContext,
                      final boolean withDepthBuffer, final int stencilBits, final boolean isRecordable) {

//		if (DEBUG) Log.v(TAG, "init:");
        sharedContext = (sharedContext != null) ? sharedContext : EGL_NO_CONTEXT;
        if (mEgl == null) {
            mEgl = (EGL10) EGLContext.getEGL();
            mEglDisplay = mEgl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY);
            if (mEglDisplay == EGL10.EGL_NO_DISPLAY) {
                throw new RuntimeException("eglGetDisplay failed");
            }
            // EGL的版本获取
            final int[] version = new int[2];
            if (!mEgl.eglInitialize(mEglDisplay, version)) {
                mEglDisplay = null;
                throw new RuntimeException("eglInitialize failed");
            }
        }
        EGLConfig config;
        if (maxClientVersion >= 3) {
            // GLES3以获取是否可行試试试
            config = getConfig(3, withDepthBuffer, stencilBits, isRecordable);
            if (config != null) {
                final EGLContext context = createContext(sharedContext, config, 3);
                if ((mEgl.eglGetError()) == EGL10.EGL_SUCCESS) {
                    // 此处例外生成不想所以checkEglError的代替在自前以检查
                    //Log.d(TAG, "Got GLES 3 config");
                    mEglConfig = new Config(config);
                    mContext = new Context(context);
                    mGlVersion = 3;
                }
            }
        }
        // GLES3以获取未能时GLES2試
        if ((maxClientVersion >= 2)
                && ((mContext == null) || (mContext.eglContext == EGL10.EGL_NO_CONTEXT))) {

            config = getConfig(2, withDepthBuffer, stencilBits, isRecordable);
            if (config == null) {
                throw new RuntimeException("chooseConfig failed");
            }
            try {
                // create EGL rendering context
                final EGLContext context = createContext(sharedContext, config, 2);
                checkEglError("eglCreateContext");
                mEglConfig = new Config(config);
                mContext = new Context(context);
                mGlVersion = 2;
            } catch (final Exception e) {
                if (isRecordable) {
                    config = getConfig(2, withDepthBuffer, stencilBits, false);
                    if (config == null) {
                        throw new RuntimeException("chooseConfig failed");
                    }
                    // create EGL rendering context
                    final EGLContext context = createContext(sharedContext, config, 2);
                    checkEglError("eglCreateContext");
                    mEglConfig = new Config(config);
                    mContext = new Context(context);
                    mGlVersion = 2;
                }
            }
        }
        if ((mContext == null) || (mContext.eglContext == EGL10.EGL_NO_CONTEXT)) {
            config = getConfig(1, withDepthBuffer, stencilBits, isRecordable);
            if (config == null) {
                throw new RuntimeException("chooseConfig failed");
            }
            // create EGL rendering context
            final EGLContext context = createContext(sharedContext, config, 1);
            checkEglError("eglCreateContext");
            mEglConfig = new Config(config);
            mContext = new Context(context);
            mGlVersion = 1;
        }
        // confirm whether the EGL rendering context is successfully created
        final int[] values = new int[1];
        mEgl.eglQueryContext(mEglDisplay,
                mContext.eglContext, EGL_CONTEXT_CLIENT_VERSION, values);
        Log.d(TAG, "EGLContext created, client version " + values[0]);
        makeDefault();
    }

    /**
     * change context to draw this window surface
     */
    private void makeCurrent(final EGLSurface surface) {
//		if (DEBUG) Log.v(TAG, "makeCurrent:");
/*		if (mEglDisplay == null) {
            if (DEBUG) Log.d(TAG, "makeCurrent:eglDisplay not initialized");
        } */
        if (surface == null || surface == EGL10.EGL_NO_SURFACE) {
            final int error = mEgl.eglGetError();
            if (error == EGL10.EGL_BAD_NATIVE_WINDOW) {
                Log.e(TAG, "makeCurrent:EGL_BAD_NATIVE_WINDOW");
            }
            return;
        }
        // attach EGL rendering context to specific EGL window surface
        if (!mEgl.eglMakeCurrent(mEglDisplay, surface, surface, mContext.eglContext)) {
            Log.w("TAG", "eglMakeCurrent" + mEgl.eglGetError());
        }
    }

    private void swap(final EGLSurface surface) {
//		if (DEBUG) Log.v(TAG, "swap:");
        if (!mEgl.eglSwapBuffers(mEglDisplay, surface)) {
            final int err = mEgl.eglGetError();
//        	if (DEBUG) Log.w(TAG, "swap:err=" + err);
        }
    }

    /**
     * swap rendering buffer with presentation time[ns]
     * presentationTimeNs is ignored on this method
     *
     */
    private void swap(final EGLSurface surface, final long ignored) {
//		if (DEBUG) Log.v(TAG, "swap:");
//		EGLExt.eglPresentationTimeANDROID(mEglDisplay, surface, presentationTimeNs);
        if (!mEgl.eglSwapBuffers(mEglDisplay, surface)) {
            final int err = mEgl.eglGetError();
//        	if (DEBUG) Log.w(TAG, "swap:err=" + err);
        }
    }

    private EGLContext createContext(
            final Context sharedContext,
            final EGLConfig config, final int version) {

//		if (DEBUG) Log.v(TAG, "createContext:");

        final int[] attrib_list = {
                EGL_CONTEXT_CLIENT_VERSION, version,
                EGL10.EGL_NONE
        };
        final EGLContext context = mEgl.eglCreateContext(
                mEglDisplay, config, sharedContext.eglContext, attrib_list);
//		checkEglError("eglCreateContext");
        return context;
    }

    private void destroyContext() {
//		if (DEBUG) Log.v(TAG, "destroyContext:");

        if (!mEgl.eglDestroyContext(mEglDisplay, mContext.eglContext)) {
            Log.e("destroyContext", "display:" + mEglDisplay
                    + " context: " + mContext.eglContext);
            Log.e(TAG, "eglDestroyContext:" + mEgl.eglGetError());
        }
        mContext = EGL_NO_CONTEXT;
    }

    private int getSurfaceWidth(final EGLSurface surface) {
        final int[] value = new int[1];
        final boolean ret = mEgl.eglQuerySurface(mEglDisplay,
                surface, EGL10.EGL_WIDTH, value);
        if (!ret) value[0] = 0;
        return value[0];
    }

    private int getSurfaceHeight(final EGLSurface surface) {
        final int[] value = new int[1];
        final boolean ret = mEgl.eglQuerySurface(mEglDisplay,
                surface, EGL10.EGL_HEIGHT, value);
        if (!ret) value[0] = 0;
        return value[0];
    }

    /**
     * nativeWindow should be one of the SurfaceView, Surface, SurfaceHolder and SurfaceTexture
     *
     */
    private EGLSurface createWindowSurface(final Object nativeWindow) {
//		if (DEBUG) Log.v(TAG, "createWindowSurface:nativeWindow=" + nativeWindow);

        final int[] surfaceAttribs = {
                EGL10.EGL_NONE
        };
        EGLSurface result = null;
        try {
            result = mEgl.eglCreateWindowSurface(mEglDisplay,
                    mEglConfig.eglConfig, nativeWindow, surfaceAttribs);
            if (result == null || result == EGL10.EGL_NO_SURFACE) {
                final int error = mEgl.eglGetError();
                if (error == EGL10.EGL_BAD_NATIVE_WINDOW) {
                    Log.e(TAG, "createWindowSurface returned EGL_BAD_NATIVE_WINDOW.");
                }
                throw new RuntimeException("createWindowSurface failed error=" + error);
            }
            makeCurrent(result);
            // 画面尺寸、格式的获取
        } catch (final Exception e) {
            Log.e(TAG, "eglCreateWindowSurface", e);
            throw new IllegalArgumentException(e);
        }
        return result;
    }

    /**
     * Creates an EGL surface associated with an offscreen buffer.
     */
    private EGLSurface createOffscreenSurface(final int width, final int height) {
//		if (DEBUG) Log.v(TAG, "createOffscreenSurface:");
        final int[] surfaceAttribs = {
                EGL10.EGL_WIDTH, width,
                EGL10.EGL_HEIGHT, height,
                EGL10.EGL_NONE
        };
        mEgl.eglWaitGL();
        EGLSurface result = null;
        try {
            result = mEgl.eglCreatePbufferSurface(mEglDisplay,
                    mEglConfig.eglConfig, surfaceAttribs);
            checkEglError("eglCreatePbufferSurface");
            if (result == null) {
                throw new RuntimeException("surface was null");
            }
        } catch (final RuntimeException e) {
            Log.e(TAG, "createOffscreenSurface", e);
        }
        return result;
    }

    private void destroyWindowSurface(EGLSurface surface) {
//		if (DEBUG) Log.v(TAG, "destroySurface:");

        if (surface != EGL10.EGL_NO_SURFACE) {
            mEgl.eglMakeCurrent(mEglDisplay,
                    EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT);
            mEgl.eglDestroySurface(mEglDisplay, surface);
        }
        surface = EGL10.EGL_NO_SURFACE;
//		if (DEBUG) Log.v(TAG, "destroySurface:finished");
    }

    private void checkEglError(final String msg) {
        int error;
        if ((error = mEgl.eglGetError()) != EGL10.EGL_SUCCESS) {
            throw new RuntimeException(msg + ": EGL error: 0x" + Integer.toHexString(error));
        }
    }

    private EGLConfig getConfig(final int version,
                                final boolean hasDepthBuffer, final int stencilBits, final boolean isRecordable) {

        int renderableType = EGL_OPENGL_ES2_BIT;
        if (version >= 3) {
            renderableType |= EGL_OPENGL_ES3_BIT_KHR;
        }
//		final int swapBehavior = dirtyRegions ? EGL_SWAP_BEHAVIOR_PRESERVED_BIT : 0;
        final int[] attribList = {
                EGL10.EGL_RENDERABLE_TYPE, renderableType,
                EGL10.EGL_RED_SIZE, 8,
                EGL10.EGL_GREEN_SIZE, 8,
                EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_ALPHA_SIZE, 8,
//        	EGL10.EGL_SURFACE_TYPE, EGL10.EGL_WINDOW_BIT | swapBehavior,
                EGL10.EGL_NONE, EGL10.EGL_NONE,    //EGL10.EGL_STENCIL_SIZE, 8,
                // this flag need to recording of MediaCodec
                EGL10.EGL_NONE, EGL10.EGL_NONE,    // EGL_RECORDABLE_ANDROID, 1,
                EGL10.EGL_NONE, EGL10.EGL_NONE,    // with_depth_buffer ? EGL10.EGL_DEPTH_SIZE : EGL10.EGL_NONE,
                // with_depth_buffer ? 16 : 0,
                EGL10.EGL_NONE
        };
        int offset = 10;
        if (stencilBits > 0) {    // 模板缓冲(始终未使用用用用)
            attribList[offset++] = EGL10.EGL_STENCIL_SIZE;
            attribList[offset++] = 8;
        }
        if (hasDepthBuffer) {    // 深度缓冲
            attribList[offset++] = EGL10.EGL_DEPTH_SIZE;
            attribList[offset++] = 16;
        }
        if (isRecordable && BuildCheck.isAndroid4_3()) {
            // MediaCodec的输入用Surface情况下
            // A-1000F(Android4.1.2)此的设置标志顺利工作い
            attribList[offset++] = EGL_RECORDABLE_ANDROID;
            attribList[offset++] = 1;
        }
        for (int i = attribList.length - 1; i >= offset; i--) {
            attribList[i] = EGL10.EGL_NONE;
        }
        EGLConfig config = internalGetConfig(attribList);
        if ((config == null) && (version == 2)) {
            if (isRecordable) {
                // EGL_RECORDABLE_ANDROID若加上失败机型也有所以移除
                final int n = attribList.length;
                for (int i = 10; i < n - 1; i += 2) {
                    if (attribList[i] == EGL_RECORDABLE_ANDROID) {
                        for (int j = i; j < n; j++) {
                            attribList[j] = EGL10.EGL_NONE;
                        }
                        break;
                    }
                }
                config = internalGetConfig(attribList);
            }
        }
        if (config == null) {
            Log.w(TAG, "try to fallback to RGB565");
            attribList[3] = 5;
            attribList[5] = 6;
            attribList[7] = 5;
            config = internalGetConfig(attribList);
        }
        return config;
    }

    private EGLConfig internalGetConfig(final int[] attribList) {
        final EGLConfig[] configs = new EGLConfig[1];
        final int[] numConfigs = new int[1];
        if (!mEgl.eglChooseConfig(mEglDisplay,
                attribList, configs, configs.length, numConfigs)) {

            return null;
        }
        return configs[0];
    }
}
