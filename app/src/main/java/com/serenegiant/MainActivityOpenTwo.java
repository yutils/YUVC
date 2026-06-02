/// *
// *  UVCCamera
// *  library and sample to access to UVC web camera on non-rooted Android device
// *
// * Copyright (c) 2014-2017 saki t_saki@serenegiant.com
// *
// *  Licensed under the Apache License, Version 2.0 (the "License");
// *  you may not use this file except in compliance with the License.
// *   You may obtain a copy of the License at
// *
// *      http://www.apache.org/licenses/LICENSE-2.0
// *
// *   Unless required by applicable law or agreed to in writing, software
// *   distributed under the License is distributed on an "AS IS" BASIS,
// *   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// *   See the License for the specific language governing permissions and
// *   limitations under the License.
// *
// *  All files in the folder are under this Apache License, Version 2.0.
// *  Files in the libjpeg-turbo, libusb, libuvc, rapidjson folder
// *  may have a different license, see the respective files.
// */
//
//package com.serenegiant;
//
//import android.Manifest;
//import android.content.pm.PackageManager;
//import android.graphics.SurfaceTexture;
//import android.hardware.usb.UsbDevice;
//import android.os.Bundle;
//import androidx.core.app.ActivityCompat;
//import androidx.core.content.ContextCompat;
//import android.util.Log;
//import android.view.Surface;
//import android.view.View;
//import android.view.View.OnClickListener;
//import android.widget.ImageButton;
//import android.widget.Toast;
//
//import com.serenegiant.common.BaseActivity;
//import com.serenegiant.usb.CameraDialog;
//import com.serenegiant.usb.IFrameCallback;
//import com.serenegiant.usb.USBMonitor;
//import com.serenegiant.usb.USBMonitor.OnDeviceConnectListener;
//import com.serenegiant.usb.USBMonitor.UsbControlBlock;
//import com.serenegiant.usb.UVCCamera;
//import com.serenegiant.usbcameracommon.UVCCameraHandler;
//import com.serenegiant.widget.CameraViewInterface;
//import com.serenegiant.widget.UVCCameraTextureView;
//import com.yujing.yuvc.R;
//
//import java.nio.ByteBuffer;
//
///**
// * Show side by side view from two camera.
// * You cane record video images from both camera, but secondarily started recording can not record
// * audio because of limitation of Android AudioRecord(only one instance of AudioRecord is available
// * on the device) now.
// */
////test7
//public final class MainActivityOpenTwo extends BaseActivity implements CameraDialog.CameraDialogParent {
//    private static final boolean DEBUG = true;    // FIXME set false when production
//    private static final String TAG = "MainActivity";
//
//    private static final float[] BANDWIDTH_FACTORS = {0.5f, 0.5f};
//
//    // for accessing USB and USB camera
//    private USBMonitor mUSBMonitor;
//
//    private UVCCameraHandler mHandlerR;
//    private CameraViewInterface mUVCCameraViewR;
//    private ImageButton mCaptureButtonR;
//
//    private UVCCameraHandler mHandlerL;
//    private CameraViewInterface mUVCCameraViewL;
//    private ImageButton mCaptureButtonL;
//
//    IFrameCallback iFrameCallback = new IFrameCallback() {
//        int i = 0;
//
//        @Override
//        public void onFrame(ByteBuffer frame) {
//            //写入磁盘
////            final ByteBuffer inputBuffer = ByteBuffer.allocate(frame.capacity());
////            inputBuffer.clear();
////            frame.position(inputBuffer.remaining());
////            frame.flip();
////            inputBuffer.put(frame);
////            if (inputBuffer.hasArray()) {
////                i++;
////                byte[] data = inputBuffer.array();
////                Bitmap bitmap = YConvert.yuv420spToBitmap(data,640,480);
////                File file = new File(YPath.getSDCard() + File.separator + "IM" + File.separator + i + ".jpg");
////                if (file.exists())
////                    file.mkdirs();
////                //YFileUtil.byteToFile(YConvert.bitmap2Bytes(bitmap), file);
////                Log.e("image", "" + file);
////            }
//        }
//    };
//
//    @Override
//    protected void onCreate(final Bundle savedInstanceState) {
//        super.onCreate(savedInstanceState);
//        setContentView(R.layout.activity_main7);
//        //申请权限
//        String[] Permissions = new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.WRITE_EXTERNAL_STORAGE};
//        for (String ps : Permissions) {
//            if (ContextCompat.checkSelfPermission(this, ps) != PackageManager.PERMISSION_GRANTED) {
//                ActivityCompat.requestPermissions(this, Permissions, 1);// 申请权限
//            }
//        }
//        findViewById(R.id.RelativeLayout1).setOnClickListener(mOnClickListener);
//        mUVCCameraViewL = findViewById(R.id.camera_view_L);
//
//        mUVCCameraViewL.setAspectRatio(UVCCamera.DEFAULT_PREVIEW_WIDTH / (float) UVCCamera.DEFAULT_PREVIEW_HEIGHT);
//        ((UVCCameraTextureView) mUVCCameraViewL).setOnClickListener(mOnClickListener);
//        mCaptureButtonL = findViewById(R.id.capture_button_L);
//        mCaptureButtonL.setOnClickListener(mOnClickListener);
//        mCaptureButtonL.setVisibility(View.INVISIBLE);
////        mHandlerL = UVCCameraHandler.createHandler(this, mUVCCameraViewL, UVCCamera.DEFAULT_PREVIEW_WIDTH, UVCCamera.DEFAULT_PREVIEW_HEIGHT, BANDWIDTH_FACTORS[1]);
//        mHandlerL = UVCCameraHandler.createHandler(this, mUVCCameraViewL, 1, UVCCamera.DEFAULT_PREVIEW_WIDTH,
//                UVCCamera.DEFAULT_PREVIEW_HEIGHT, UVCCamera.FRAME_FORMAT_MJPEG, BANDWIDTH_FACTORS[0], iFrameCallback);
//
//        mUVCCameraViewR = findViewById(R.id.camera_view_R);
//        mUVCCameraViewR.setAspectRatio(UVCCamera.DEFAULT_PREVIEW_WIDTH / (float) UVCCamera.DEFAULT_PREVIEW_HEIGHT);
//        ((UVCCameraTextureView) mUVCCameraViewR).setOnClickListener(mOnClickListener);
//        mCaptureButtonR = findViewById(R.id.capture_button_R);
//        mCaptureButtonR.setOnClickListener(mOnClickListener);
//        mCaptureButtonR.setVisibility(View.INVISIBLE);
//        //mHandlerR = UVCCameraHandler.createHandler(this, mUVCCameraViewR, UVCCamera.DEFAULT_PREVIEW_WIDTH, UVCCamera.DEFAULT_PREVIEW_HEIGHT, BANDWIDTH_FACTORS[1]);
//        mHandlerR = UVCCameraHandler.createHandler(this, mUVCCameraViewR, UVCCamera.DEFAULT_PREVIEW_WIDTH, UVCCamera.DEFAULT_PREVIEW_HEIGHT, BANDWIDTH_FACTORS[1]);
//        mUSBMonitor = new USBMonitor(this, mOnDeviceConnectListener);
//
//    }
//
//
//    @Override
//    protected void onStart() {
//        super.onStart();
//        mUSBMonitor.register();
//        if (mUVCCameraViewR != null)
//            mUVCCameraViewR.onResume();
//        if (mUVCCameraViewL != null)
//            mUVCCameraViewL.onResume();
//    }
//
//    @Override
//    protected void onStop() {
//        mHandlerR.close();
//        if (mUVCCameraViewR != null)
//            mUVCCameraViewR.onPause();
//        mHandlerL.close();
//        mCaptureButtonR.setVisibility(View.INVISIBLE);
//        if (mUVCCameraViewL != null)
//            mUVCCameraViewL.onPause();
//        mCaptureButtonL.setVisibility(View.INVISIBLE);
//        mUSBMonitor.unregister();
//        super.onStop();
//    }
//
//    @Override
//    protected void onDestroy() {
//        if (mHandlerR != null) {
//            mHandlerR = null;
//        }
//        if (mHandlerL != null) {
//            mHandlerL = null;
//        }
//        if (mUSBMonitor != null) {
//            mUSBMonitor.destroy();
//            mUSBMonitor = null;
//        }
//        mUVCCameraViewR = null;
//        mCaptureButtonR = null;
//        mUVCCameraViewL = null;
//        mCaptureButtonL = null;
//        super.onDestroy();
//        android.os.Process.killProcess(android.os.Process.myPid());   //获取PID
//        System.exit(0);   //常规java、c#的标准退出法，返回值为0代表正常退出
//    }
//
//    private final OnClickListener mOnClickListener = new OnClickListener() {
//        @Override
//        public void onClick(final View view) {
//            int id = view.getId();
//            if (id == R.id.camera_view_L) {
//                if (mHandlerL != null) {
//                    if (!mHandlerL.isOpened()) {
//                        CameraDialog.showDialog(MainActivityOpenTwo.this);
//                    } else {
//                        mHandlerL.close();
//                        setCameraButton();
//                    }
//                }
//            } else if (id == R.id.capture_button_L) {
//                if (mHandlerL != null) {
//                    if (mHandlerL.isOpened()) {
//                        if (checkPermissionWriteExternalStorage() && checkPermissionAudio()) {
//                            if (!mHandlerL.isRecording()) {
//                                mCaptureButtonL.setColorFilter(0xffff0000);    // turn red
//                                mHandlerL.startRecording();
//                            } else {
//                                mCaptureButtonL.setColorFilter(0);    // return to default color
//                                mHandlerL.stopRecording();
//                            }
//                        }
//                    }
//                }
//            } else if (id == R.id.camera_view_R) {
//                if (mHandlerR != null) {
//                    if (!mHandlerR.isOpened()) {
//                        CameraDialog.showDialog(MainActivityOpenTwo.this);
//                    } else {
//                        mHandlerR.close();
//                        setCameraButton();
//                    }
//                }
//            } else if (id == R.id.capture_button_R) {
//                if (mHandlerR != null) {
//                    if (mHandlerR.isOpened()) {
//                        if (checkPermissionWriteExternalStorage() && checkPermissionAudio()) {
//                            if (!mHandlerR.isRecording()) {
//                                mCaptureButtonR.setColorFilter(0xffff0000);    // turn red
//                                mHandlerR.startRecording();
//                            } else {
//                                mCaptureButtonR.setColorFilter(0);    // return to default color
//                                mHandlerR.stopRecording();
//                            }
//                        }
//                    }
//                }
//            }
//        }
//    };
//
//    private final OnDeviceConnectListener mOnDeviceConnectListener = new OnDeviceConnectListener() {
//        @Override
//        public void onAttach(final UsbDevice device) {
//            if (DEBUG) Log.v(TAG, "onAttach:" + device);
//            Toast.makeText(MainActivityOpenTwo.this, "USB_DEVICE_ATTACHED", Toast.LENGTH_SHORT).show();
//            //连接上了device，就用requestPermission去初始化。然后会进入onConnect方法
//            //mUSBMonitor.requestPermission(device);
//        }
//
//        @Override
//        public void onConnect(final UsbDevice device, final UsbControlBlock ctrlBlock, final boolean createNew) {
//            if (DEBUG) Log.v(TAG, "\"■■■■■■■■■■■■■■■■onConnect:" + device);
//
//            //if (device.getProductId()==33290)
//            if (!mHandlerL.isOpened()) {
//                mHandlerL.open(ctrlBlock);
//                final SurfaceTexture st = mUVCCameraViewL.getSurfaceTexture();
//                mHandlerL.startPreview(new Surface(st));
//                runOnUiThread(() -> mCaptureButtonL.setVisibility(View.VISIBLE));
//            }
//            //if (device.getProductId()==33291)
//            if (!mHandlerR.isOpened()) {
//                mHandlerR.open(ctrlBlock);
//                final SurfaceTexture st = mUVCCameraViewR.getSurfaceTexture();
//                mHandlerR.startPreview(new Surface(st));
//                runOnUiThread(() -> mCaptureButtonR.setVisibility(View.VISIBLE));
//            }
//
//        }
//
//        @Override
//        public void onDisconnect(final UsbDevice device, final UsbControlBlock ctrlBlock) {
//            if (DEBUG) Log.v(TAG, "onDisconnect:" + device);
//            if ((mHandlerL != null) && !mHandlerL.isEqual(device)) {
//                queueEvent(() -> {
//                    mHandlerL.close();
//                    setCameraButton();
//                }, 0);
//            } else if ((mHandlerR != null) && !mHandlerR.isEqual(device)) {
//                queueEvent(() -> {
//                    mHandlerR.close();
//                    setCameraButton();
//                }, 0);
//            }
//        }
//
//        @Override
//        public void onDettach(final UsbDevice device) {
//            if (DEBUG) Log.v(TAG, "onDettach:" + device);
//            Toast.makeText(MainActivityOpenTwo.this, "USB_DEVICE_DETACHED", Toast.LENGTH_SHORT).show();
//        }
//
//        @Override
//        public void onCancel(final UsbDevice device) {
//            if (DEBUG) Log.v(TAG, "onCancel:");
//        }
//    };
//
//    /**
//     * to access from CameraDialog
//     *
//     * @return
//     */
//    @Override
//    public USBMonitor getUSBMonitor() {
//        return mUSBMonitor;
//    }
//
//    @Override
//    public void onDialogResult(boolean canceled) {
//        if (canceled) {
//            runOnUiThread(() -> setCameraButton(), 0);
//        }
//    }
//
//    private void setCameraButton() {
//        runOnUiThread(() -> {
//            if ((mHandlerL != null) && !mHandlerL.isOpened() && (mCaptureButtonL != null)) {
//                mCaptureButtonL.setVisibility(View.INVISIBLE);
//            }
//            if ((mHandlerR != null) && !mHandlerR.isOpened() && (mCaptureButtonR != null)) {
//                mCaptureButtonR.setVisibility(View.INVISIBLE);
//            }
//        }, 0);
//    }
//}
