package com.serenegiant.utils;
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

import android.util.Log;

import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.LinkedBlockingQueue;

public abstract class MessageTask implements Runnable {
    //	private static final boolean DEBUG = false;	// FIXME 正式运行时请设为 false
    private static final String TAG = MessageTask.class.getSimpleName();

    public static class TaskBreak extends RuntimeException {
    }

    protected static final class Request {
        int request;
        int arg1;
        int arg2;
        Object obj;
        int request_for_result;
        Object result;

        private Request() {
            request = request_for_result = REQUEST_TASK_NON;
        }

        /**
         * @param _request minus value is reserved internal use
         */
        public Request(final int _request, final int _arg1, final int _arg2, final Object _obj) {
            request = _request;
            arg1 = _arg1;
            arg2 = _arg2;
            obj = _obj;
            request_for_result = REQUEST_TASK_NON;
        }

        public void setResult(final Object result) {
            synchronized (this) {
                this.result = result;
                request = request_for_result = REQUEST_TASK_NON;
                notifyAll();
            }
        }

        @Override
        public boolean equals(final Object o) {
            return (o instanceof Request)
                    ? (request == ((Request) o).request)
                      && (request_for_result == ((Request) o).request_for_result)
                      && (arg1 == ((Request) o).arg1)
                      && (arg2 == ((Request) o).arg2)
                      && (obj == ((Request) o).obj)
                    : super.equals(o);
        }
    }

    // minus values and zero are reserved for internal use
    protected static final int REQUEST_TASK_NON = 0;
    protected static final int REQUEST_TASK_RUN = -1;
    protected static final int REQUEST_TASK_RUN_AND_WAIT = -2;
    protected static final int REQUEST_TASK_START = -8;
    protected static final int REQUEST_TASK_QUIT = -9;

    private final Object mSync = new Object();
    /**
     * 池/队列尺寸, -1则无限制
     */
    private final int mMaxRequest;
    private final LinkedBlockingQueue<Request> mRequestPool;    // FIXME 此ArrayList在时方速いか也
    private final LinkedBlockingDeque<Request> mRequestQueue;
    private volatile boolean mIsRunning, mFinished;
    private Thread mWorkerThread;

    /**
     * 构造函数
     * 池&队列尺寸无限制
     * 池空以生成
     */
    public MessageTask() {
        mMaxRequest = -1;
        mRequestPool = new LinkedBlockingQueue<>();
        mRequestQueue = new LinkedBlockingDeque<>();
    }

    /**
     * 构造函数
     * 池&队列尺寸无限制
     *
     * @param init_num 放入池Request的初期数指定
     */
    public MessageTask(final int init_num) {
        mMaxRequest = -1;
        mRequestPool = new LinkedBlockingQueue<>();
        mRequestQueue = new LinkedBlockingDeque<>();
        for (int i = 0; i < init_num; i++) {
            if (!mRequestPool.offer(new Request())) break;
        }
    }

    /**
     * 构造函数
     * 池及队列最大可能尺寸指定初始化
     *
     * @param max_request 队列的最大尺寸指定
     * @param init_num    放入池Request的初期数指定, max_request比也大若可切り捨
     */
    public MessageTask(final int max_request, final int init_num) {
        mMaxRequest = max_request;
        mRequestPool = new LinkedBlockingQueue<>(max_request);
        mRequestQueue = new LinkedBlockingDeque<>(max_request);
        for (int i = 0; i < init_num; i++) {
            if (!mRequestPool.offer(new Request())) break;
        }
    }

    /**
     * 初始化要求。継承类的从构造函数调用此与
     * 参数onInit在传入被
     *
     */
    protected void init(final int arg1, final int arg2, final Object obj) {
        mFinished = false;
        mRequestQueue.offer(obtain(REQUEST_TASK_START, arg1, arg2, obj));
//		offer(REQUEST_TASK_START, arg1, arg2, obj);
    }

    /**
     * 初期化処理
     */
    protected abstract void onInit(final int arg1, final int arg2, final Object obj);

    /**
     * 要求处理循环开始直前在调用若
     */
    protected abstract void onStart();

    /**
     * onStop的直前在调用被, interrupt已时调用不会
     */
    protected void onBeforeStop() {
    }

    /**
     * 停止处理, interrupt已时调用不会
     */
    protected abstract void onStop();

    /**
     * onStop後在调用会。onStop以例外発生也调用若
     */
    protected abstract void onRelease();

    /**
     * 消息处理循环中以的错误发生时的处理
     * 默认true返消息处理循环終了
     *
     * @return true返回与消息处理循环終了
     */
    protected boolean onError(final Exception e) {
//		if (DEBUG) Log.w(TAG, e);
        return true;
    }

    /**
     * 要求消息的处理(内部消息来い)
     * TaskBreakthrow与要求消息处理循环終了
     */
    protected abstract Object processRequest(final int request, final int arg1, final int arg2, final Object obj) throws TaskBreak;

    /**
     * 要求消息取り出处理(要求无消息时会阻塞)
     */
    protected Request takeRequest() throws InterruptedException {
        return mRequestQueue.take();
    }

    public boolean waitReady() {
        synchronized (mSync) {
            while (!mIsRunning && !mFinished) {
                try {
                    mSync.wait(500);
                } catch (final InterruptedException e) {
                    break;
                }
            }
            return mIsRunning;
        }
    }

    public boolean isRunning() {
        return mIsRunning;
    }

    public boolean isFinished() {
        return mFinished;
    }

    @Override
    public void run() {
        Request request = null;
        mIsRunning = true;
        try {
            request = mRequestQueue.take();
        } catch (final InterruptedException e) {
            mIsRunning = false;
            mFinished = true;
        }
        synchronized (mSync) {
            if (mIsRunning) {
                mWorkerThread = Thread.currentThread();
                try {
                    onInit(request.arg1, request.arg2, request.obj);
                } catch (final Exception e) {
                    Log.w(TAG, e);
                    mIsRunning = false;
                    mFinished = true;
                }
            }
            mSync.notifyAll();
        }
        if (mIsRunning) {
            try {
                onStart();
            } catch (final Exception e) {
                if (callOnError(e)) {
                    mIsRunning = false;
                    mFinished = true;
                }
            }
        }
        LOOP:
        while (mIsRunning) {
            try {
                request = takeRequest();
                switch (request.request) {
                    case REQUEST_TASK_NON:
                        break;
                    case REQUEST_TASK_QUIT:
                        break LOOP;
                    case REQUEST_TASK_RUN:
                        if (request.obj instanceof Runnable)
                            try {
                                ((Runnable) request.obj).run();
                            } catch (final Exception e) {
                                if (callOnError(e))
                                    break LOOP;
                            }
                        break;
                    case REQUEST_TASK_RUN_AND_WAIT:
                        try {
                            request.setResult(processRequest(request.request_for_result, request.arg1, request.arg2, request.obj));
                        } catch (final TaskBreak e) {
                            request.setResult(null);
                            break LOOP;
                        } catch (final Exception e) {
                            request.setResult(null);
                            if (callOnError(e))
                                break LOOP;
                        }
                        break;
                    default:
                        try {
                            processRequest(request.request, request.arg1, request.arg2, request.obj);
                        } catch (final TaskBreak e) {
                            break LOOP;
                        } catch (final Exception e) {
                            if (callOnError(e))
                                break LOOP;
                        }
                        break;
                }
                request.request = request.request_for_result = REQUEST_TASK_NON;
                // 到池返却
                mRequestPool.offer(request);
            } catch (final InterruptedException e) {
                break;
            }
        }
        final boolean interrupted = Thread.interrupted();
        synchronized (mSync) {
            mWorkerThread = null;
            mIsRunning = false;
            mFinished = true;
        }
        if (!interrupted) {
            try {
                onBeforeStop();
                onStop();
            } catch (final Exception e) {
                callOnError(e);
            }
        }
        try {
            onRelease();
        } catch (final Exception e) {
            // callOnError(e);
        }
        synchronized (mSync) {
            mSync.notifyAll();
        }
    }

    /**
     * 错误处理。onError调用。
     * true返回与要求消息处理循环終了
     *
     */
    protected boolean callOnError(final Exception e) {
        try {
            return onError(e);
        } catch (final Exception e2) {
//			if (DEBUG) Log.e(TAG, "exception occurred in callOnError", e);
        }
        return true;
    }

    /**
     * Request从池Request获取
     * 池空情况下新規在生成
     *
     * @param request minus values and zero are reserved
     * @return Request
     */
    protected Request obtain(final int request, final int arg1, final int arg2, final Object obj) {
        Request req = mRequestPool.poll();
        if (req != null) {
            req.request = request;
            req.arg1 = arg1;
            req.arg2 = arg2;
            req.obj = obj;
        } else {
            req = new Request(request, arg1, arg2, obj);
        }
        return req;
    }

    /**
     * offer request to run on worker thread
     *
     * @param request minus values and zero are reserved
     * @return true if success offer
     */
    public boolean offer(final int request, final int arg1, final int arg2, final Object obj) {
        return !mFinished && mRequestQueue.offer(obtain(request, arg1, arg2, obj));
    }

    /**
     * offer request to run on worker thread
     *
     * @param request minus values and zero are reserved
     * @return true if success offer
     */
    public boolean offer(final int request, final int arg1, final Object obj) {
        return !mFinished && mRequestQueue.offer(obtain(request, arg1, 0, obj));
    }

    /**
     * offer request to run on worker thread
     *
     * @param request minus values and zero are reserved
     */
    public void offer(final int request, final int arg1, final int arg2) {
        if (!mFinished && mIsRunning) {
            mRequestQueue.offer(obtain(request, arg1, arg2, null));
        }
    }

    /**
     * offer request to run on worker thread
     *
     * @param request minus values and zero are reserved
     * @return true if success offer
     */
    public boolean offer(final int request, final int arg1) {
        return !mFinished && mIsRunning && mRequestQueue.offer(obtain(request, arg1, 0, null));
    }

    /**
     * offer request to run on worker thread
     *
     * @param request minus values and zero are reserved
     * @return true if success offer
     */
    public boolean offer(final int request) {
        return !mFinished && mIsRunning && mRequestQueue.offer(obtain(request, 0, 0, null));
    }

    /**
     * offer request to run on worker thread
     *
     * @param request minus values and zero are reserved
     * @return true if success offer
     */
    public boolean offer(final int request, final Object obj) {
        return !mFinished && mIsRunning && mRequestQueue.offer(obtain(request, 0, 0, obj));
    }

    /**
     * offer request to run on worker thread on top of the request queue
     *
     * @param request minus values and zero are reserved
     */
    public boolean offerFirst(final int request, final int arg1, final int arg2, final Object obj) {
        return !mFinished && mIsRunning && mRequestQueue.offerFirst(obtain(request, arg1, arg2, obj));
    }

    /**
     * offer request to run on worker thread and wait for result
     * caller thread is blocked until the request finished running on worker thread
     * FIXME 此的方法MessageTask执行中的线程上以调用会死锁
     *
     */
    public void offerAndWait(final int request, final int arg1, final int arg2, final Object obj) {
        if (!mFinished && (request > REQUEST_TASK_NON)) {
            final Request req = obtain(REQUEST_TASK_RUN_AND_WAIT, arg1, arg2, obj);
            synchronized (req) {
                req.request_for_result = request;
                req.result = null;
                mRequestQueue.offer(req);
                while (mIsRunning && (req.request_for_result != REQUEST_TASK_NON)) {
                    try {
                        req.wait(100);
                    } catch (final InterruptedException e) {
                        break;
                    }
                }
            }
        } else {
        }
    }

    /**
     * request to run on worker thread
     *
     * @return true if success queue
     */
    public boolean queueEvent(final Runnable task) {
        return !mFinished && (task != null) && offer(REQUEST_TASK_RUN, task);
    }

    public void removeRequest(final Request request) {
        for (final Request req : mRequestQueue) {
            if (!mIsRunning || mFinished) break;
            if (req.equals(request)) {
                mRequestQueue.remove(req);
                mRequestPool.offer(req);
            }
        }
    }

    public void removeRequest(final int request) {
        for (final Request req : mRequestQueue) {
            if (!mIsRunning || mFinished) break;
            if (req.request == request) {
                mRequestQueue.remove(req);
                mRequestPool.offer(req);
            }
        }
    }

    /**
     * request terminate worker thread and release all related resources
     */
    public void release() {
        release(false);
    }

    /**
     * request terminate worker thread and release all related resources
     *
     * @param interrupt true则执行中的任务interrupt
     */
    public void release(final boolean interrupt) {
        final boolean b = mIsRunning;
        mIsRunning = false;
        if (!mFinished) {
            mRequestQueue.clear();
            mRequestQueue.offerFirst(obtain(REQUEST_TASK_QUIT, 0, 0, null));
            synchronized (mSync) {
                if (b) {
                    final long current = Thread.currentThread().getId();
                    final long id = mWorkerThread != null ? mWorkerThread.getId() : current;
                    if (id != current) {
                        if (interrupt && (mWorkerThread != null)) {
                            mWorkerThread.interrupt();
                        }
                        while (!mFinished) {
                            try {
                                mSync.wait(300);
                            } catch (final InterruptedException e) {
                                // ignore
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * 执行中的任务終了後释放
     */
    public void releaseSelf() {
        mIsRunning = false;
        if (!mFinished) {
            mRequestQueue.clear();
            mRequestQueue.offerFirst(obtain(REQUEST_TASK_QUIT, 0, 0, null));
        }
    }

    /**
     * processRequest内运行消息循环非常終了させ用于的辅助方法
     * 単在TaskBreakthrow仅
     *
     */
    public void userBreak() throws TaskBreak {
        throw new TaskBreak();
    }
}
