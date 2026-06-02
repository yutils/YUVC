package com.serenegiant.media;
/*
 * aAndUsb
 * Copyright (c) 2014-2017 saki t_saki@serenegiant.com
 * Distributed under the terms of the GNU Lesser General Public License (LGPL v3.0) License.
 * License details are in the file license.txt, distributed as part of this software.
 */

import android.annotation.SuppressLint;
import android.content.Context;

import androidx.documentfile.provider.DocumentFile;

import java.io.IOException;

@SuppressLint("NewApi")
public class MediaAVRecorder extends AbstractMediaAVRecorder {
    //	private static final boolean DEBUG = false;	// FIXME 実働時はfalseにすること
    private static final String TAG = MediaAVRecorder.class.getSimpleName();

    /**
     * コンストラクタ
     *
     * @param context
     * @param callback
     * @param ext        出力ファイルの拡張子
     * @param saveTreeId
     * @throws IOException
     */
    public MediaAVRecorder(final Context context,
                           final RecorderCallback callback,
                           final String ext, final int saveTreeId)
            throws IOException {

        super(context, callback, null, ext, saveTreeId);
    }

    /**
     * コンストラクタ
     *
     * @param context
     * @param callback
     * @param prefix
     * @param _ext
     * @param saveTreeId
     * @throws IOException
     */
    public MediaAVRecorder(final Context context,
                           final RecorderCallback callback,
                           final String prefix, final String _ext, final int saveTreeId)
            throws IOException {

        super(context, callback, prefix, _ext, saveTreeId);
    }

    /**
     * コンストラクタ
     *
     * @param context
     * @param callback
     * @param saveTreeId
     * @param dirs       savedTreeIdが示すディレクトリからの相対ディレクトリパス, nullならsavedTreeIdが示すディレクトリ
     * @param fileName
     * @throws IOException
     */
    public MediaAVRecorder(final Context context,
                           final RecorderCallback callback,
                           final int saveTreeId, final String dirs, final String fileName)
            throws IOException {

        super(context, callback, saveTreeId, dirs, fileName);
    }

    /**
     * コンストラクタ
     *
     * @param context
     * @param callback
     * @param output
     * @throws IOException
     */
    public MediaAVRecorder(final Context context,
                           final RecorderCallback callback,
                           final DocumentFile output) throws IOException {

        super(context, callback, output);
    }

    /**
     * コンストラクタ
     *
     * @param context
     * @param callback
     * @param outputPath
     * @throws IOException
     */
    public MediaAVRecorder(final Context context,
                           final RecorderCallback callback,
                           final String outputPath)
            throws IOException {

        super(context, callback, outputPath);
    }

    @Override
    protected void setupMuxer(final int fd) throws IOException {
        setMuxer(createMuxer(fd));
    }

    @Override
    protected void setupMuxer(final String output) throws IOException {
        setMuxer(createMuxer(output));
    }

    @Override
    protected void setupMuxer(
            final Context context,
            final DocumentFile output) throws IOException {

        setMuxer(createMuxer(context, output));
    }

}
