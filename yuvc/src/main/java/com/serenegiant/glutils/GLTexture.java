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
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.opengl.Matrix;
import android.text.TextUtils;

import java.io.IOException;

/**
 * OpenGL|ES的纹理操作用的辅助类
 */
public class GLTexture implements ITexture {
//	private static final boolean DEBUG = false;	// FIXME 正式运行时请设为 false
//	private static final String TAG = "GLTexture";

    /* package */final int mTextureTarget;
    /* package */final int mTextureUnit;
    /* package */ int mTextureId;
    /* package */final float[] mTexMatrix = new float[16];    // 纹理变换矩阵
    /* package */ int mTexWidth, mTexHeight;
    /* package */ int mImageWidth, mImageHeight;

    /**
     * 构造函数
     * 纹理单元始终GL_TEXTURE0的以多个的纹理同时在使えい
     *
     * @param width        纹理尺寸
     * @param height       纹理尺寸
     * @param filter_param 纹理的插值方法指定 GL_LINEAR与かGL_NEAREST
     */
    public GLTexture(final int width, final int height, final int filter_param) {
        this(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE0, width, height, filter_param);
    }

    /**
     * 构造函数
     *
     * @param texTarget    GL_TEXTURE_EXTERNAL_OES不行
     * @param width        纹理尺寸
     * @param height       纹理尺寸
     * @param filter_param 纹理的插值方法指定 GL_LINEAR与かGL_NEAREST
     */
    public GLTexture(final int texTarget, final int texUnit,
                     final int width, final int height, final int filter_param) {
//		if (DEBUG) Log.v(TAG, String.format("构造函数(%d,%d)", width, height));
        mTextureTarget = texTarget;
        mTextureUnit = texUnit;
        // 纹理使用位图縦横尺寸2的乗数否则不行。
        // 更在、如果多级纹理正方形以不行
        // 指定的width/height与同じか更大2的倍数在
        int w = 32;
        for (; w < width; w <<= 1) ;
        int h = 32;
        for (; h < height; h <<= 1) ;
        if (mTexWidth != w || mTexHeight != h) {
            mTexWidth = w;
            mTexHeight = h;
        }
//		if (DEBUG) Log.v(TAG, String.format("texSize(%d,%d)", mTexWidth, mTexHeight));
        mTextureId = GLHelper.initTex(mTextureTarget, filter_param);
        // 纹理的内存領域確保
        GLES20.glTexImage2D(mTextureTarget,
                0,                            // 多级纹理级别0(不多级纹理)
                GLES20.GL_RGBA,                // 内部格式
                mTexWidth, mTexHeight,        // 尺寸
                0,                            // 境界幅
                GLES20.GL_RGBA,                // 传入数据的格式
                GLES20.GL_UNSIGNED_BYTE,    // 数据的型
                null);                        // 像素数据無
        // 纹理变换矩阵初始化
        Matrix.setIdentityM(mTexMatrix, 0);
        mTexMatrix[0] = width / (float) mTexWidth;
        mTexMatrix[5] = height / (float) mTexHeight;
//		if (DEBUG) Log.v(TAG, "GLTexture:id=" + mTextureId);
    }

    @Override
    protected void finalize() throws Throwable {
        try {
            release();    // GL上下文内不是可能性因有而不太良但
        } finally {
            super.finalize();
        }
    }

    /**
     * 纹理销毁
     * GL上下文/EGL渲染上下文内以调用此与
     */
    @Override
    public void release() {
//		if (DEBUG) Log.v(TAG, "release：");
        if (mTextureId > 0) {
            GLHelper.deleteTex(mTextureId);
            mTextureId = 0;
        }
    }

    /**
     * 此的实例以管理正在使用的纹理有效在(绑定)
     */
    @Override
    public void bind() {
//		if (DEBUG) Log.v(TAG, "bind:");
        GLES20.glActiveTexture(mTextureUnit);    // 纹理单元選択
        GLES20.glBindTexture(mTextureTarget, mTextureId);
    }

    /**
     * 此的实例以管理正在使用的纹理无效在(解绑)
     */
    @Override
    public void unbind() {
//		if (DEBUG) Log.v(TAG, "unbind:");
        GLES20.glActiveTexture(mTextureUnit);    // 纹理单元選択
        GLES20.glBindTexture(mTextureTarget, 0);
    }

    /**
     * 纹理目标获取(GL_TEXTURE_2D)
     *
     */
    @Override
    public int getTexTarget() {
        return mTextureTarget;
    }

    /**
     * 纹理名称获取
     *
     */
    @Override
    public int getTexture() {
        return mTextureId;
    }

    /**
     * 纹理坐标変換行列获取(内部配列原样返回的以変更时要注意)
     *
     */
    @Override
    public float[] getTexMatrix() {
        return mTexMatrix;
    }

    /**
     * 纹理坐标変換行列的副本获取
     *
     * @param matrix 領域检查因未设置offset位置从16個以上確保预先
     */
    @Override
    public void getTexMatrix(final float[] matrix, final int offset) {
        System.arraycopy(mTexMatrix, 0, matrix, offset, mTexMatrix.length);
    }

    /**
     * 纹理宽度获取
     *
     */
    @Override
    public int getTexWidth() {
        return mTexWidth;
    }

    /**
     * 纹理高度获取
     *
     */
    @Override
    public int getTexHeight() {
        return mTexHeight;
    }

    /**
     * 指定从文件画像纹理读取
     * 文件存在是否不读取须IOException/NullPointerException生成
     *
     */
    @Override
    public void loadTexture(final String filePath) throws NullPointerException, IOException {
//		if (DEBUG) Log.v(TAG, "loadTexture:path=" + filePath);
        if (TextUtils.isEmpty(filePath))
            throw new NullPointerException("image file path should not be a null");
        final BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;    // 不生成 Bitmap在尺寸等的信息だ获取
        BitmapFactory.decodeFile(filePath, options);
        // 纹理尺寸内在指定的图像容纳用于的子采样值求め
        final int imageWidth = options.outWidth;
        final int imageHeight = options.outHeight;
        int inSampleSize = 1;    // 子采样尺寸
        if ((imageHeight > mTexHeight) || (imageWidth > mTexWidth)) {
            if (imageWidth > imageHeight) {
                inSampleSize = (int) Math.ceil(imageHeight / (float) mTexHeight);
            } else {
                inSampleSize = (int) Math.ceil(imageWidth / (float) mTexWidth);
            }
        }
//		if (DEBUG) Log.v(TAG, String.format("image(%d,%d),tex(%d,%d),inSampleSize=%d",
// 			imageWidth, imageHeight, mTexWidth, mTexHeight, inSampleSize));
        // 実際的读取处理
        options.inSampleSize = inSampleSize;
        options.inJustDecodeBounds = false;
        loadTexture(BitmapFactory.decodeFile(filePath, options));
    }

    /**
     * 指定的位图纹理读取
     *
     */
    public void loadTexture(final Bitmap bitmap) throws NullPointerException {
        mImageWidth = bitmap.getWidth();    // 读取んだ图像的尺寸获取
        mImageHeight = bitmap.getHeight();
        Bitmap texture = Bitmap.createBitmap(mTexWidth, mTexHeight, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(texture);
        canvas.drawBitmap(bitmap, 0, 0, null);
        bitmap.recycle();
        // 纹理坐标变换矩阵设置(读取んだ图像尺寸纹理尺寸在以适配缩放变换)
        Matrix.setIdentityM(mTexMatrix, 0);
        mTexMatrix[0] = mImageWidth / (float) mTexWidth;
        mTexMatrix[5] = mImageHeight / (float) mTexHeight;
//		if (DEBUG) Log.v(TAG, String.format("image(%d,%d),scale(%f,%f)",
// 			mImageWidth, mImageHeight, mMvpMatrix[0], mMvpMatrix[5]));
        bind();
        GLUtils.texImage2D(mTextureTarget, 0, texture, 0);
        unbind();
        texture.recycle();
    }
}
