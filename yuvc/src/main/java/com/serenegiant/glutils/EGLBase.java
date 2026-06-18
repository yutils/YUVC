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

import android.os.Build;

/**
 * EGL渲染上下文生成＆使用用于的辅助类
 */
public abstract class EGLBase {
    public static final Object EGL_LOCK = new Object();

    public static final int EGL_RECORDABLE_ANDROID = 0x3142;
    public static final int EGL_CONTEXT_CLIENT_VERSION = 0x3098;
    public static final int EGL_OPENGL_ES2_BIT = 4;
    public static final int EGL_OPENGL_ES3_BIT_KHR = 0x0040;
//	public static final int EGL_SWAP_BEHAVIOR_PRESERVED_BIT = 0x0400;

    /**
     * EGL生成的辅助方法, 环境在根据EGLBase10或EGLBase14生成
     * maxClientVersion=3, 模板无缓冲
     *
     */
    public static EGLBase createFrom(final IContext sharedContext,
                                     final boolean withDepthBuffer, final boolean isRecordable) {

        return createFrom(3, sharedContext, withDepthBuffer, 0, isRecordable);
    }

    /**
     * EGL生成的辅助方法, 环境在根据EGLBase10或EGLBase14生成
     * maxClientVersion=3
     *
     */
    public static EGLBase createFrom(final IContext sharedContext,
                                     final boolean withDepthBuffer, final int stencilBits, final boolean isRecordable) {

        return createFrom(3, sharedContext,
                withDepthBuffer, stencilBits, isRecordable);
    }

    /**
     * EGL生成的辅助方法, 环境在根据EGLBase10或EGLBase14生成
     *
     * @param withDepthBuffer true则16位的深度缓冲有り, false则无深度缓冲
     * @param stencilBits     0以下则无模板缓冲
     */
    public static EGLBase createFrom(final int maxClientVersion,
                                     final IContext sharedContext, final boolean withDepthBuffer,
                                     final int stencilBits, final boolean isRecordable) {

        if (isEGL14Supported() && ((sharedContext == null)
                || (sharedContext instanceof EGLBase14.Context))) {

            return new EGLBase14(maxClientVersion,
                    (EGLBase14.Context) sharedContext,
                    withDepthBuffer, stencilBits, isRecordable);
        } else {
            return new EGLBase10(maxClientVersion,
                    (EGLBase10.Context) sharedContext,
                    withDepthBuffer, stencilBits, isRecordable);
        }
    }

    /**
     * EGL渲染上下文的持有类
     */
    public static abstract class IContext {
        public abstract long getNativeHandle();

        public abstract Object getEGLContext();
    }

    /**
     * EGL配置的持有类
     */
    public static abstract class IConfig {
    }

    /**
     * EGL渲染上下文紐付绘制对象
     */
    public interface IEglSurface {
        void makeCurrent();

        void swap();

        IContext getContext();

        /**
         * swap with presentation time[ns]
         * only works well now when using EGLBase14
         *
         */
        void swap(final long presentationTimeNs);

        void release();

        boolean isValid();
    }

    public static boolean isEGL14Supported() {
        return (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR2);
    }

    /**
     * 相关资源销毁
     */
    public abstract void release();

    /**
     * GLES在字符串查询
     *
     */
    public abstract String queryString(final int what);

    /**
     * GLES版本获取
     *
     * @return 1, 2或3
     */
    public abstract int getGlVersion();

    /**
     * EGL渲染上下文获取
     * 此的EGLBase实例使っ生成时EglSurfacemakeCurrent时状态以
     * eglGetCurrentContext调用的与一緒
     *
     */
    public abstract IContext getContext();

    /**
     * EGL配置获取
     *
     */
    public abstract IConfig getConfig();

    /**
     * 指定的Surface从EglSurface生成
     * 生成时EglSurfacemakeCurrent时状態以戻
     *
     * @param nativeWindow Surface/SurfaceTexture/SurfaceHolder
     */
    public abstract IEglSurface createFromSurface(final Object nativeWindow);

    /**
     * 指定的大尺寸的离屏EglSurface生成
     * 生成时EglSurfacemakeCurrent时状态以戻
     *
     * @param width PBuffer离屏的尺寸(0以下不行)
     */
    public abstract IEglSurface createOffscreen(final int width, final int height);

    /**
     * EGL渲染上下文与线程的紐付解除
     */
    public abstract void makeDefault();

    /**
     * eglWaitGL与eglWaitNative调用
     * <p>
     * eglWaitGL: 命令队列内的全部命令転送, GLES20.glFinish()与同様的効果
     * eglWaitNative: GPU側的绘制处理終了直到执行阻塞
     */
    public abstract void sync();
}
