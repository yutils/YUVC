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

public interface IRenderer extends IRendererCommon {

    /**
     * 相关全部资源释放。再利用不能
     */
    void release();

    /**
     * 描画先的Surface设置
     *
     */
    void setSurface(final Surface surface);

    /**
     * 描画先的Surface设置
     *
     */
    void setSurface(final SurfaceTexture surface);

    /**
     * Surface尺寸変更
     *
     */
    void resize(final int width, final int height);

    /**
     * 描画要求
     *
     */
    void requestRender(final Object... args);
}
