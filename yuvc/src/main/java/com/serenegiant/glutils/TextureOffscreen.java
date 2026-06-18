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

import android.graphics.Bitmap;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.opengl.Matrix;
import android.util.Log;

/**
 * 纹理OpenGL|ES以绘制用于的离屏绘制类
 * 将纹理作为颜色缓冲FBO在分配
 */
public class TextureOffscreen {
    private static final boolean DEBUG = false;
    private static final String TAG = "TextureOffscreen";

    private static final boolean DEFAULT_ADJUST_POWER2 = false;

    private final int TEX_TARGET;
    private final int TEX_UNIT;
    private final boolean mHasDepthBuffer, mAdjustPower2;
    /**
     * 绘制区域尺寸
     */
    private int mWidth, mHeight;
    /**
     * 纹理尺寸
     */
    private int mTexWidth, mTexHeight;
    /**
     * 离屏的颜色缓冲使纹理名
     */
    private int mFBOTextureName = -1;
    /**
     * // 离屏用的缓冲对象
     */
    private int mDepthBufferObj = -1, mFrameBufferObj = -1;
    /**
     * 纹理坐标変換行列
     */
    private final float[] mTexMatrix = new float[16];

    /**
     * 构造函数(GL_TEXTURE_2D), 深度缓冲無
     * 纹理单元GL_TEXTURE0
     *
     */
    public TextureOffscreen(final int width, final int height) {
        this(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE0, -1,
                width, height, false, DEFAULT_ADJUST_POWER2);
    }

    /**
     * 构造函数(GL_TEXTURE_2D), 深度缓冲無
     * 纹理单元GL_TEXTURE0
     *
     */
    public TextureOffscreen(final int tex_unit,
                            final int width, final int height) {

        this(GLES20.GL_TEXTURE_2D, tex_unit, -1,
                width, height,
                false, DEFAULT_ADJUST_POWER2);
    }

    /**
     * 构造函数(GL_TEXTURE_2D)
     * 纹理单元GL_TEXTURE0
     *
     * @param width            dimension of offscreen(width)
     * @param height           dimension of offscreen(height)
     * @param use_depth_buffer set true if you use depth buffer. the depth is fixed as 16bits
     */
    public TextureOffscreen(final int width, final int height,
                            final boolean use_depth_buffer) {

        this(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE0, -1,
                width, height, use_depth_buffer, DEFAULT_ADJUST_POWER2);
    }

    /**
     * 既存的纹理(GL_TEXTURE_2D)wrap用于的构造函数
     * 纹理单元GL_TEXTURE0
     *
     */
    public TextureOffscreen(final int tex_unit,
                            final int width, final int height, final boolean use_depth_buffer) {

        this(GLES20.GL_TEXTURE_2D, tex_unit, -1,
                width, height,
                use_depth_buffer, DEFAULT_ADJUST_POWER2);
    }

    /**
     * 构造函数(GL_TEXTURE_2D)
     * 纹理单元GL_TEXTURE0
     *
     */
    public TextureOffscreen(final int width, final int height,
                            final boolean use_depth_buffer, final boolean adjust_power2) {

        this(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE0, -1,
                width, height, use_depth_buffer, adjust_power2);
    }

    /**
     * 构造函数(GL_TEXTURE_2D)
     *
     */
    public TextureOffscreen(final int tex_unit,
                            final int width, final int height,
                            final boolean use_depth_buffer, final boolean adjust_power2) {

        this(GLES20.GL_TEXTURE_2D, tex_unit, -1,
                width, height, use_depth_buffer, adjust_power2);
    }

    /**
     * 既存的纹理(GL_TEXTURE_2D)wrap用于的构造函数, 无深度缓冲
     *
     */
    public TextureOffscreen(final int tex_unit, final int tex_id,
                            final int width, final int height) {

        this(GLES20.GL_TEXTURE_2D, tex_unit, tex_id,
                width, height,
                false, DEFAULT_ADJUST_POWER2);
    }

    /**
     * 既存的纹理(GL_TEXTURE_2D)wrap用于的构造函数
     *
     */
    public TextureOffscreen(final int tex_unit, final int tex_id,
                            final int width, final int height, final boolean use_depth_buffer) {

        this(GLES20.GL_TEXTURE_2D, tex_unit, tex_id,
                width, height,
                use_depth_buffer, DEFAULT_ADJUST_POWER2);
    }

    /**
     * 既存的纹理wrap用于的构造函数
     *
     * @param tex_target GL_TEXTURE_2D
     */
    public TextureOffscreen(final int tex_target, final int tex_unit, final int tex_id,
                            final int width, final int height,
                            final boolean use_depth_buffer, final boolean adjust_power2) {

        if (DEBUG) Log.v(TAG, "Constructor");
        TEX_TARGET = tex_target;
        TEX_UNIT = tex_unit;
        mWidth = width;
        mHeight = height;
        mHasDepthBuffer = use_depth_buffer;
        mAdjustPower2 = adjust_power2;

        createFrameBuffer(width, height);
        int tex = tex_id;
        if (tex < 0) {
            tex = genTexture(tex_target, tex_unit, mTexWidth, mTexHeight);
        }
        assignTexture(tex, width, height);
    }

    /**
     * 销毁
     */
    public void release() {
        if (DEBUG) Log.v(TAG, "release");
        releaseFrameBuffer();
    }

    /**
     * 离屏绘制用的渲染缓冲切换
     * Viewport也変更因而必要若unbind後在Viewport的設定做
     */
    public void bind() {
//		if (DEBUG) Log.v(TAG, "bind:");
        GLES20.glActiveTexture(TEX_UNIT);
        GLES20.glBindTexture(TEX_TARGET, mFBOTextureName);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, mFrameBufferObj);
        GLES20.glViewport(0, 0, mWidth, mHeight);
    }

    /**
     * 默认的渲染缓冲戻
     */
    public void unbind() {
//		if (DEBUG) Log.v(TAG, "unbind:");
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glActiveTexture(TEX_UNIT);
        GLES20.glBindTexture(TEX_TARGET, 0);
    }

    private final float[] mResultMatrix = new float[16];

    /**
     * get copy of texture matrix
     *
     */
    public float[] getTexMatrix() {
        System.arraycopy(mTexMatrix, 0, mResultMatrix, 0, 16);
        return mResultMatrix;
    }

    /**
     * 纹理坐标変換行列获取(内部配列直接返回的以変更时要注意)
     *
     */
    public float[] getRawTexMatrix() {
        return mTexMatrix;
    }

    /**
     * 纹理变换矩阵的副本返回
     * 領域检查因未设置offset位置从16個以上確保预先
     *
     */
    public void getTexMatrix(final float[] matrix, final int offset) {
        System.arraycopy(mTexMatrix, 0, matrix, offset, mTexMatrix.length);
    }

    /**
     * 离屏纹理名获取
     * 到这个离屏写入んだ画像纹理作为使っ他的绘制执行情况在使用以き
     *
     */
    public int getTexture() {
        return mFBOTextureName;
    }

    /**
     * 指定将纹理到这个离屏分配
     */
    public void assignTexture(final int texture_name,
                              final int width, final int height) {

        if ((width > mTexWidth) || (height > mTexHeight)) {
            mWidth = width;
            mHeight = height;
            releaseFrameBuffer();
            createFrameBuffer(width, height);
        }
        mFBOTextureName = texture_name;
        GLES20.glActiveTexture(TEX_UNIT);
        // 帧缓冲对象bind
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, mFrameBufferObj);
        GLHelper.checkGlError("glBindFramebuffer " + mFrameBufferObj);
        // 帧缓冲中创建颜色缓冲(纹理)连接
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                TEX_TARGET, mFBOTextureName, 0);
        GLHelper.checkGlError("glFramebufferTexture2D");

        if (mHasDepthBuffer) {
            // 帧缓冲中创建深度缓冲连接
            GLES20.glFramebufferRenderbuffer(GLES20.GL_FRAMEBUFFER,
                    GLES20.GL_DEPTH_ATTACHMENT, GLES20.GL_RENDERBUFFER, mDepthBufferObj);
            GLHelper.checkGlError("glFramebufferRenderbuffer");
        }

        // 正常在終了是否已確認
        final int status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER);
        if (status != GLES20.GL_FRAMEBUFFER_COMPLETE) {
            throw new RuntimeException("Framebuffer not complete, status=" + status);
        }

        // 默认的帧缓冲戻
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);

        // 纹理坐标変換行列初始化
        Matrix.setIdentityM(mTexMatrix, 0);
        mTexMatrix[0] = width / (float) mTexWidth;
        mTexMatrix[5] = height / (float) mTexHeight;
    }

    /**
     * Bitmap从纹理读取
     */
    public void loadBitmap(final Bitmap bitmap) {
        final int width = bitmap.getWidth();
        final int height = bitmap.getHeight();
        if ((width > mTexWidth) || (height > mTexHeight)) {
            mWidth = width;
            mHeight = height;
            releaseFrameBuffer();
            createFrameBuffer(width, height);
        }
        GLES20.glActiveTexture(TEX_UNIT);
        GLES20.glBindTexture(TEX_TARGET, mFBOTextureName);
        GLUtils.texImage2D(TEX_TARGET, 0, bitmap, 0);
        GLES20.glBindTexture(TEX_TARGET, 0);
        // initialize texture matrix
        Matrix.setIdentityM(mTexMatrix, 0);
        mTexMatrix[0] = width / (float) mTexWidth;
        mTexMatrix[5] = height / (float) mTexHeight;
    }

    /**
     * 颜色缓冲的用于将纹理生成
     *
     */
    private static int genTexture(final int tex_target, final int tex_unit,
                                  final int tex_width, final int tex_height) {
        // 颜色缓冲的用于将纹理生成
        final int tex_name = GLHelper.initTex(tex_target, tex_unit,
                GLES20.GL_LINEAR, GLES20.GL_LINEAR, GLES20.GL_CLAMP_TO_EDGE);
        // 纹理的内存領域確保
        GLES20.glTexImage2D(tex_target, 0, GLES20.GL_RGBA, tex_width, tex_height, 0,
                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        GLHelper.checkGlError("glTexImage2D");
        return tex_name;
    }

    /**
     * 离屏绘制用的帧缓冲对象生成
     */
    private void createFrameBuffer(final int width, final int height) {
        final int[] ids = new int[1];

        if (mAdjustPower2) {
            // 纹理的尺寸2的乗数在
            int w = 1;
            for (; w < width; w <<= 1) ;
            int h = 1;
            for (; h < height; h <<= 1) ;
            if (mTexWidth != w || mTexHeight != h) {
                mTexWidth = w;
                mTexHeight = h;
            }
        } else {
            mTexWidth = width;
            mTexHeight = height;
        }

        if (mHasDepthBuffer) {
            // 深度缓冲必要場合、渲染缓冲对象生成、初始化
            GLES20.glGenRenderbuffers(1, ids, 0);
            mDepthBufferObj = ids[0];
            GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, mDepthBufferObj);
            // 深度缓冲16位
            GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER,
                    GLES20.GL_DEPTH_COMPONENT16, mTexWidth, mTexHeight);
        }
        // 帧缓冲对象生成bind
        GLES20.glGenFramebuffers(1, ids, 0);
        GLHelper.checkGlError("glGenFramebuffers");
        mFrameBufferObj = ids[0];
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, mFrameBufferObj);
        GLHelper.checkGlError("glBindFramebuffer " + mFrameBufferObj);

        // 默认的帧缓冲戻
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);

    }

    /**
     * 离屏帧缓冲销毁
     */
    private void releaseFrameBuffer() {
        final int[] names = new int[1];
        // 有深度缓冲時是深度缓冲销毁
        if (mDepthBufferObj >= 0) {
            names[0] = mDepthBufferObj;
            GLES20.glDeleteRenderbuffers(1, names, 0);
            mDepthBufferObj = -1;
        }
        // 离屏的颜色缓冲用的纹理销毁
        if (mFBOTextureName >= 0) {
            names[0] = mFBOTextureName;
            GLES20.glDeleteTextures(1, names, 0);
            mFBOTextureName = -1;
        }
        // 离屏的帧缓冲对象销毁
        if (mFrameBufferObj >= 0) {
            names[0] = mFrameBufferObj;
            GLES20.glDeleteFramebuffers(1, names, 0);
            mFrameBufferObj = -1;
        }
    }

    /**
     * get dimension(width) of this offscreen
     *
     */
    public int getWidth() {
        return mWidth;
    }

    /**
     * get dimension(height) of this offscreen
     *
     */
    public int getHeight() {
        return mHeight;
    }

    /**
     * get backing texture dimension(width) of this offscreen
     *
     */
    public int getTexWidth() {
        return mTexWidth;
    }

    /**
     * get backing texture dimension(height) of this offscreen
     *
     */
    public int getTexHeight() {
        return mTexHeight;
    }

    public int getTexTarget() {
        return TEX_TARGET;
    }

    public int getTexUnit() {
        return TEX_UNIT;
    }
}
