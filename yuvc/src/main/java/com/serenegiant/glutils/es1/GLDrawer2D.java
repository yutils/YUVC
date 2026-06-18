package com.serenegiant.glutils.es1;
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

import static com.serenegiant.glutils.ShaderConst.GL_TEXTURE_2D;
import static com.serenegiant.glutils.ShaderConst.GL_TEXTURE_EXTERNAL_OES;

import android.opengl.GLES10;
import android.opengl.Matrix;

import com.serenegiant.glutils.IDrawer2D;
import com.serenegiant.glutils.ITexture;
import com.serenegiant.glutils.TextureOffscreen;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

public class GLDrawer2D implements IDrawer2D {
    private static final float[] VERTICES = {1.0f, 1.0f, -1.0f, 1.0f, 1.0f, -1.0f, -1.0f, -1.0f};
    private static final float[] TEXCOORD = {1.0f, 1.0f, 0.0f, 1.0f, 1.0f, 0.0f, 0.0f, 0.0f};
    private static final int FLOAT_SZ = Float.SIZE / 8;
    private static final int VERTEX_NUM = 4;
    private static final int VERTEX_SZ = VERTEX_NUM * 2;

    private final float[] mMvpMatrix = new float[16];
    private final FloatBuffer pVertex;
    private final FloatBuffer pTexCoord;
    private final int mTexTarget;

    /**
     * 构造函数
     * GL上下文/EGL渲染上下文有效状態以呼否则不行
     *
     * @param isOES 外部纹理(GL_TEXTURE_EXTERNAL_OES)使用場合true。通常的2D纹理的话false
     */
    public GLDrawer2D(final boolean isOES) {
        mTexTarget = isOES ? GL_TEXTURE_EXTERNAL_OES : GL_TEXTURE_2D;
        pVertex = ByteBuffer.allocateDirect(VERTEX_SZ * FLOAT_SZ)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        pVertex.put(VERTICES);
        pVertex.flip();
        pTexCoord = ByteBuffer.allocateDirect(VERTEX_SZ * FLOAT_SZ)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        pTexCoord.put(TEXCOORD);
        pTexCoord.flip();
        // 模型视图变换矩阵初始化
        Matrix.setIdentityM(mMvpMatrix, 0);
    }

    @Override
    public void release() {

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

    @Override
    public void draw(final int texId, final float[] tex_matrix, final int offset) {
        // FIXME Matrix適用
        GLES10.glEnableClientState(GLES10.GL_VERTEX_ARRAY);
        pVertex.position(0);
        GLES10.glVertexPointer(2, GLES10.GL_FLOAT, VERTEX_SZ, pVertex);
//--------------------------------------------------------------------------------
        GLES10.glEnableClientState(GLES10.GL_TEXTURE_COORD_ARRAY);
        pTexCoord.position(0);
        GLES10.glTexCoordPointer(VERTEX_NUM, GLES10.GL_FLOAT, VERTEX_SZ, pTexCoord);
        GLES10.glActiveTexture(GLES10.GL_TEXTURE0);
        GLES10.glBindTexture(mTexTarget, texId);
//--------------------------------------------------------------------------------
        GLES10.glDrawArrays(GLES10.GL_TRIANGLE_STRIP, 0, VERTEX_NUM);
//--------------------------------------------------------------------------------
        GLES10.glBindTexture(mTexTarget, 0);
        GLES10.glDisableClientState(GLES10.GL_TEXTURE_COORD_ARRAY);
//--------------------------------------------------------------------------------
        GLES10.glDisableClientState(GLES10.GL_VERTEX_ARRAY);
    }

    @Override
    public void draw(final ITexture texture) {
        draw(texture.getTexture(), texture.getTexMatrix(), 0);
    }

    @Override
    public void draw(final TextureOffscreen offscreen) {
        draw(offscreen.getTexture(), offscreen.getTexMatrix(), 0);
    }
}
