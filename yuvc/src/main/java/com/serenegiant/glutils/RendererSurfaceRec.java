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

import android.opengl.GLES20;
import android.opengl.Matrix;

import com.serenegiant.utils.Time;

/**
 * 同じ内容的类因是EffectRendererHolder/RendererHolder的的内部类外在出时
 */
class RendererSurfaceRec {

    /**
     * 工厂方法
     *
     * @param maxFps 0以下则最大绘制帧率制限, あまり正確不是
     */
    static RendererSurfaceRec newInstance(final EGLBase egl,
                                          final Object surface, final int maxFps) {

        return (maxFps > 0)
                ? new RendererSurfaceRecHasWait(egl, surface, maxFps)
                : new RendererSurfaceRec(egl, surface);    // no limitation of maxFps
    }

    /**
     * 元各分配描画用Surface
     */
    private Object mSurface;
    /**
     * 分配绘制用Surface元在生成时OpenGL|ES以绘制為的EglSurface
     */
    private EGLBase.IEglSurface mTargetSurface;
    final float[] mMvpMatrix = new float[16];
    protected volatile boolean mEnable = true;

    /**
     * 构造函数, 工厂方法的使用强制用于private
     *
     */
    private RendererSurfaceRec(final EGLBase egl, final Object surface) {
        mSurface = surface;
        mTargetSurface = egl.createFromSurface(surface);
        Matrix.setIdentityM(mMvpMatrix, 0);
    }

    /**
     * 生成时EglSurface销毁
     */
    public void release() {
        if (mTargetSurface != null) {
            mTargetSurface.release();
            mTargetSurface = null;
        }
        mSurface = null;
    }

    /**
     * Surface有效是否获取
     *
     */
    public boolean isValid() {
        return (mTargetSurface != null) && mTargetSurface.isValid();
    }

    private void check() throws IllegalStateException {
        if (mTargetSurface == null) {
            throw new IllegalStateException("already released");
        }
    }

    /**
     * Surface向的绘制有效是否获取
     *
     */
    public boolean isEnabled() {
        return mEnable;
    }

    /**
     * Surface向的绘制一时的在有效/无效在
     *
     */
    public void setEnabled(final boolean enable) {
        mEnable = enable;
    }

    public boolean canDraw() {
        return mEnable;
    }

    public void draw(final GLDrawer2D drawer, final int textId, final float[] texMatrix) {
        if (mTargetSurface != null) {
            mTargetSurface.makeCurrent();
            // 本来映像全面在描画因而#glClear以清除必要虽无
            // 挂起机型因有クリア与
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            drawer.setMvpMatrix(mMvpMatrix, 0);
            drawer.draw(textId, texMatrix, 0);
            mTargetSurface.swap();
        }
    }

    /**
     * 指定的色以全面塗填满
     *
     */
    public void clear(final int color) {
        if (mTargetSurface != null) {
            mTargetSurface.makeCurrent();
            GLES20.glClearColor(
                    ((color & 0x00ff0000) >>> 16) / 255.0f,    // R
                    ((color & 0x0000ff00) >>> 8) / 255.0f,    // G
                    ((color & 0x000000ff)) / 255.0f,        // B
                    ((color & 0xff000000) >>> 24) / 255.0f    // A
            );
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            mTargetSurface.swap();
        }
    }

    /**
     * #draw的代替在OpenGL|ES2使っ自前以绘制时
     * #makeCurrent以渲染上下文切り替之后
     * 绘制後#swap调用
     */
    public void makeCurrent() throws IllegalStateException {
        check();
        mTargetSurface.makeCurrent();
    }

    /**
     * #draw的代替在OpenGL|ES2使っ自前以绘制时
     * #makeCurrent以渲染上下文切り替之后
     * 绘制後#swap调用
     */
    public void swap() throws IllegalStateException {
        check();
        mTargetSurface.swap();
    }

    private static class RendererSurfaceRecHasWait extends RendererSurfaceRec {
        private long mNextDraw;
        private final long mIntervalsNs;

        /**
         * 构造函数, 工厂方法的使用强制用于private
         *
         * @param maxFps 正数
         */
        private RendererSurfaceRecHasWait(final EGLBase egl,
                                          final Object surface, final int maxFps) {

            super(egl, surface);
            mIntervalsNs = 1000000000L / maxFps;
            mNextDraw = Time.nanoTime() + mIntervalsNs;
        }

        @Override
        public boolean canDraw() {
            return mEnable && (Time.nanoTime() - mNextDraw > 0);
        }

        @Override
        public void draw(final GLDrawer2D drawer,
                         final int textId, final float[] texMatrix) {

            mNextDraw = Time.nanoTime() + mIntervalsNs;
            super.draw(drawer, textId, texMatrix);
        }
    }

}
