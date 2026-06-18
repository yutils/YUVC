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

import static com.serenegiant.glutils.ShaderConst.FRAGMENT_SHADER_SIMPLE;
import static com.serenegiant.glutils.ShaderConst.FRAGMENT_SHADER_SIMPLE_OES;
import static com.serenegiant.glutils.ShaderConst.GL_TEXTURE_2D;
import static com.serenegiant.glutils.ShaderConst.GL_TEXTURE_EXTERNAL_OES;
import static com.serenegiant.glutils.ShaderConst.VERTEX_SHADER;

import android.opengl.GLES20;
import android.opengl.Matrix;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * 绘制領域全面将纹理2D绘制用于的辅助类
 */
public class GLDrawer2D implements IDrawer2dES2 {
//	private static final boolean DEBUG = false; // FIXME set false on release
//	private static final String TAG = "GLDrawer2D";

    private static final float[] VERTICES = {1.0f, 1.0f, -1.0f, 1.0f, 1.0f, -1.0f, -1.0f, -1.0f};
    private static final float[] TEXCOORD = {1.0f, 1.0f, 0.0f, 1.0f, 1.0f, 0.0f, 0.0f, 0.0f};
    private static final int FLOAT_SZ = Float.SIZE / 8;

    private final int VERTEX_NUM;
    private final int VERTEX_SZ;
    private final FloatBuffer pVertex;
    private final FloatBuffer pTexCoord;
    private final int mTexTarget;
    private int hProgram;
    int maPositionLoc;
    int maTextureCoordLoc;
    int muMVPMatrixLoc;
    int muTexMatrixLoc;
    private final float[] mMvpMatrix = new float[16];

    /**
     * 构造函数
     * GL上下文/EGL渲染上下文有效状態以呼否则不行
     *
     * @param isOES 外部纹理(GL_TEXTURE_EXTERNAL_OES)使用場合true。
     *              通常的2D纹理的话false
     */
    public GLDrawer2D(final boolean isOES) {
        this(VERTICES, TEXCOORD, isOES);
    }

    /**
     * 构造函数
     * GL上下文/EGL渲染上下文有效状态以调用否则不行
     *
     * @param vertices 顶点坐标, float8個 = (x,y) x 4对
     * @param texcoord 纹理坐标, float8個 = (s,t) x 4对
     * @param isOES    外部纹理(GL_TEXTURE_EXTERNAL_OES)使用場合true。
     *                 通常的2D纹理的话false
     */
    public GLDrawer2D(final float[] vertices,
                      final float[] texcoord, final boolean isOES) {

        VERTEX_NUM = Math.min(
                vertices != null ? vertices.length : 0,
                texcoord != null ? texcoord.length : 0) / 2;
        VERTEX_SZ = VERTEX_NUM * 2;

        mTexTarget = isOES ? GL_TEXTURE_EXTERNAL_OES : GL_TEXTURE_2D;
        pVertex = ByteBuffer.allocateDirect(VERTEX_SZ * FLOAT_SZ)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        pVertex.put(vertices);
        pVertex.flip();
        pTexCoord = ByteBuffer.allocateDirect(VERTEX_SZ * FLOAT_SZ)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        pTexCoord.put(texcoord);
        pTexCoord.flip();

        if (isOES) {
            hProgram = GLHelper.loadShader(VERTEX_SHADER, FRAGMENT_SHADER_SIMPLE_OES);
        } else {
            hProgram = GLHelper.loadShader(VERTEX_SHADER, FRAGMENT_SHADER_SIMPLE);
        }
        // 模型视图变换矩阵初始化
        Matrix.setIdentityM(mMvpMatrix, 0);
        init();
    }

    /**
     * 销毁处理。GL上下文/EGL渲染上下文内以调用否则不行
     */
    @Override
    public void release() {
        if (hProgram >= 0) {
            GLES20.glDeleteProgram(hProgram);
        }
        hProgram = -1;
    }

    /**
     * 外部纹理使是否
     *
     */
    public boolean isOES() {
        return mTexTarget == GL_TEXTURE_EXTERNAL_OES;
    }

    /**
     * 模型视图变换矩阵获取(内部配列直接返回的以変更时要注意)
     *
     */
    @Override
    public float[] getMvpMatrix() {
        return mMvpMatrix;
    }

    /**
     * 模型视图变换矩阵在行列分配
     *
     * @param matrix 領域检查因未设置offset从16個以上必須
     */
    @Override
    public IDrawer2D setMvpMatrix(final float[] matrix, final int offset) {
        System.arraycopy(matrix, offset, mMvpMatrix, 0, 16);
        return this;
    }

    /**
     * 模型视图变换矩阵的副本获取
     *
     * @param matrix 領域检查因未设置offset从16個以上必須
     */
    @Override
    public void getMvpMatrix(final float[] matrix, final int offset) {
        System.arraycopy(mMvpMatrix, 0, matrix, offset, 16);
    }

    /**
     * 指定的纹理指定的纹理变换矩阵使っ绘制区域整个在绘制用于的辅助方法
     * 本类实例的模型视图变换矩阵設定若已设置也適用已状态以绘制
     *
     * @param texId      texture ID
     * @param tex_matrix 纹理变换矩阵、null则若以前在適用已再利用会。
     *                   区域检查因未设置offset从16個以上確保预先
     */
    @Override
    public synchronized void draw(final int texId,
                                  final float[] tex_matrix, final int offset) {

//		if (DEBUG) Log.v(TAG, "draw");
        if (hProgram < 0) return;
        GLES20.glUseProgram(hProgram);
        if (tex_matrix != null) {
            // 纹理变换矩阵指定已時
            GLES20.glUniformMatrix4fv(muTexMatrixLoc, 1, false, tex_matrix, offset);
        }
        // 模型视图变换矩阵设置
        GLES20.glUniformMatrix4fv(muMVPMatrixLoc, 1, false, mMvpMatrix, 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(mTexTarget, texId);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, VERTEX_NUM);
        GLES20.glBindTexture(mTexTarget, 0);
        GLES20.glUseProgram(0);
    }

    /**
     * Texture对象绘制用于的辅助方法
     * Texture对象管理正在纹理名称与纹理坐标变换矩阵使っ绘制
     *
     */
    @Override
    public void draw(final ITexture texture) {
        draw(texture.getTexture(), texture.getTexMatrix(), 0);
    }

    /**
     * TextureOffscreen对象绘制用于的辅助方法
     *
     */
    @Override
    public void draw(final TextureOffscreen offscreen) {
        draw(offscreen.getTexture(), offscreen.getTexMatrix(), 0);
    }

    /**
     * 纹理名称生成的辅助方法
     * GLHelper#initTex调用だ
     *
     * @return texture ID
     */
    public int initTex() {
        return GLHelper.initTex(mTexTarget, GLES20.GL_NEAREST);
    }

    /**
     * 纹理名称销毁的辅助方法
     * GLHelper.deleteTex调用だ
     *
     */
    public void deleteTex(final int hTex) {
        GLHelper.deleteTex(hTex);
    }

    /**
     * 顶点着色器、片段着色器変更
     * GL上下文/EGL渲染上下文内以调用否则不行
     * glUseProgram调用若た状态以返
     *
     * @param vs 顶点着色器字符串
     * @param fs 片段着色器字符串
     */
    public synchronized void updateShader(final String vs, final String fs) {
        release();
        hProgram = GLHelper.loadShader(vs, fs);
        init();
    }

    /**
     * 片段着色器変更
     * GL上下文/EGL渲染上下文内以调用否则不行
     * glUseProgram调用若た状态以返
     *
     * @param fs 片段着色器字符串
     */
    public void updateShader(final String fs) {
        updateShader(VERTEX_SHADER, fs);
    }

    /**
     * 顶点着色器、将片段着色器设为默认戻
     */
    public void resetShader() {
        release();
        if (isOES()) {
            hProgram = GLHelper.loadShader(VERTEX_SHADER, FRAGMENT_SHADER_SIMPLE_OES);
        } else {
            hProgram = GLHelper.loadShader(VERTEX_SHADER, FRAGMENT_SHADER_SIMPLE);
        }
        init();
    }

    /**
     * 属性变量的位置获取
     * glUseProgram调用若た状态以返
     *
     */
    @Override
    public int glGetAttribLocation(final String name) {
        GLES20.glUseProgram(hProgram);
        return GLES20.glGetAttribLocation(hProgram, name);
    }

    /**
     * 统一变量的位置获取
     * glUseProgram调用若た状态以返
     *
     */
    @Override
    public int glGetUniformLocation(final String name) {
        GLES20.glUseProgram(hProgram);
        return GLES20.glGetUniformLocation(hProgram, name);
    }

    /**
     * glUseProgram调用若た状态以返
     */
    @Override
    public void glUseProgram() {
        GLES20.glUseProgram(hProgram);
    }

    /**
     * 着色器程序変更时的初始化处理
     * glUseProgram调用若た状态以返
     */
    private void init() {
        GLES20.glUseProgram(hProgram);
        maPositionLoc = GLES20.glGetAttribLocation(hProgram, "aPosition");
        maTextureCoordLoc = GLES20.glGetAttribLocation(hProgram, "aTextureCoord");
        muMVPMatrixLoc = GLES20.glGetUniformLocation(hProgram, "uMVPMatrix");
        muTexMatrixLoc = GLES20.glGetUniformLocation(hProgram, "uTexMatrix");
        //
        GLES20.glUniformMatrix4fv(muMVPMatrixLoc,
                1, false, mMvpMatrix, 0);
        GLES20.glUniformMatrix4fv(muTexMatrixLoc,
                1, false, mMvpMatrix, 0);
        GLES20.glVertexAttribPointer(maPositionLoc,
                2, GLES20.GL_FLOAT, false, VERTEX_SZ, pVertex);
        GLES20.glVertexAttribPointer(maTextureCoordLoc,
                2, GLES20.GL_FLOAT, false, VERTEX_SZ, pTexCoord);
        GLES20.glEnableVertexAttribArray(maPositionLoc);
        GLES20.glEnableVertexAttribArray(maTextureCoordLoc);
    }
}
