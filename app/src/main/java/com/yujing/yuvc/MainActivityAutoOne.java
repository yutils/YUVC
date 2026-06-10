package com.yujing.yuvc;

import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.hardware.usb.UsbDevice;

import androidx.annotation.NonNull;
import android.widget.Button;
import android.widget.Toast;

import com.serenegiant.widget.UVCCameraTextureView;
import com.yujing.base.YBaseActivity;
import com.yujing.utils.YBitmapUtil;
import com.yujing.utils.YDelay;
import com.yujing.utils.YImageDialog;
import com.yujing.utils.YToast;
import com.yujing.utils.YUtils;
import com.yujing.uvc.Assembly;
import com.yujing.uvc.BitmapListener;
import com.yujing.uvc.Utils;
import com.yujing.uvc.YUVC;
import com.yujing.uvc.YUVCListener;
import com.yujing.yuvc.databinding.ActivityMain1Binding;

public class MainActivityAutoOne extends YBaseActivity<ActivityMain1Binding> {
    YUVC yuvc;
    UVCCameraTextureView[] UVCCameraTextureViews;
    Button[] btTakePictures;
    Button[] btStarts;
    Button[] btStops;

    public MainActivityAutoOne() {
        super(R.layout.activity_main1);
    }

    @Override
    protected void init() {
        //找控件
        UVCCameraTextureViews = new UVCCameraTextureView[]{binding.cameraSurfaceview1, binding.cameraSurfaceview2, binding.cameraSurfaceview3, binding.cameraSurfaceview4};
        btTakePictures = new Button[]{binding.btTakePicture1, binding.btTakePicture2, binding.btTakePicture3, binding.btTakePicture4};
        btStarts = new Button[]{binding.btAdd1, binding.btAdd2, binding.btAdd3, binding.btAdd4};
        btStops = new Button[]{binding.btRemove1, binding.btRemove2, binding.btRemove3, binding.btRemove4};

        //跳转
        binding.btNew.setOnClickListener(v -> startActivity(MainActivityAutoTwo.class));
        //退出
        binding.btExit.setOnClickListener(v -> finish());
        //权限
        YImageDialog.setDefaultFullScreen(true);

        yuvc = new YUVC(this);
        binding.tv1.setText("摄像头列表\n");
        Boolean[] grays = new Boolean[yuvc.getUsbDevice().size()];//摄像头颜色

        for (int i = 0; i < yuvc.getUsbDevice().size(); i++) {
            final int finalI = i;
            UsbDevice item = yuvc.getUsbDevice().get(finalI);

            binding.tv1.setText(binding.tv1.getText().toString() + "摄像头：" + (finalI + 1) + " 供应商ID：" + item.getVendorId() + " 设备ID：" + item.getProductId() + " 驱动名称：" + item.getDeviceName() + (i < yuvc.getUsbDevice().size() - 1 ? "\n" : ""));
            if (finalI <= 4) {
                //视频宽高
                int width = 640, height = 480;
                //每帧图片
                BitmapListener bitmapYListener = bitmap -> {
                    if ((boolean) btTakePictures[finalI].getTag()) {
                        btTakePictures[finalI].setTag(false);
                        //显示图片
                        runOnUiThread(() -> {
                            YImageDialog.show(MainActivityAutoOne.this, bitmap);
                            Toast.makeText(MainActivityAutoOne.this, "分辨率：" + bitmap.getWidth() + "*" + bitmap.getHeight(), Toast.LENGTH_LONG).show();
                        });
                    }
                    //判断摄像头颜色
                    new Thread(() -> {
                        grays[finalI] = YBitmapUtil.isGray(bitmap, 4, 1);
                        //显示图片
                        runOnUiThread(() -> {
                            StringBuilder s = new StringBuilder("摄像头类型\n");
                            for (int j = 0; j < grays.length; j++) {
                                Boolean b = grays[j];
                                s.append(j + 1).append("号摄像头：").append((b == null) ? "未知" : (b ? "黑白" : "彩色")).append((j < grays.length - 1 ? "\n" : ""));
                            }
                            binding.tv2.setText(s.toString());
                        });
                    }).start();
                };

                //每帧数据
                YUVCListener yuvcListener = data -> {
                    if ((boolean) btTakePictures[finalI].getTag()) {
                        btTakePictures[finalI].setTag(false);
                        long time = System.currentTimeMillis();
                        Bitmap bitmap = Utils.nv21ToBitmap(data, width, height, getApplicationContext());
                        //显示图片
                        runOnUiThread(() -> {
                            YImageDialog.show(MainActivityAutoOne.this, bitmap);
                            Toast.makeText(MainActivityAutoOne.this, "分辨率：" + bitmap.getWidth() + "*" + bitmap.getHeight() + "\n延迟：" + (System.currentTimeMillis() - time), Toast.LENGTH_LONG).show();
                        });
                    }
                };

                Assembly assembly = new Assembly();
                assembly.pId = item.getProductId();
                assembly.mUVCCameraView = UVCCameraTextureViews[finalI];
                assembly.bitmapYListener = bitmapYListener;
                //assembly.yuvcListener = yuvcListener;
                assembly.width = width;
                assembly.height = height;

                yuvc.add(assembly);
                //设置拍照按键
                btTakePictures[finalI].setTag(false);
                btTakePictures[finalI].setOnClickListener(v -> btTakePictures[finalI].setTag(true));
                //设置重启按键
                btStarts[finalI].setOnClickListener(v -> {
                    yuvc.reStart(item.getProductId());
                    binding.tvTips.setText("设备ID：" + item.getProductId());
                });
                //设置退出按键
                btStops[finalI].setOnClickListener(v -> yuvc.onStop(item.getProductId()));
            }
        }

        //4秒后自动重启
        yuvc.autoRestart();
        //10秒后，检查状况
        YDelay.run(1000 * 10, () -> {
            for (Assembly item : yuvc.getAssemblies())
                if (!item.runSuccess) YToast.show("摄像头启动失败");
        });
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (yuvc != null) {
            yuvc.onConfigurationChanged();
        }
    }

    /**
     * 窗口焦点改变监听
     */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus)
            YUtils.setImmersive(this, true);
    }

    @Override
    public void onStart() {
        super.onStart();
        yuvc.onStart();
    }

    @Override
    public void onResume() {
        super.onResume();
    }

    @Override
    public void onStop() {
        yuvc.onStop();
        super.onStop();
    }

    @Override
    public void onPause() {
        super.onPause();
    }

    @Override
    public void finish() {
        yuvc.onStop();
        super.finish();
    }

    @Override
    public void onDestroy() {
        yuvc.onDestroy();
        super.onDestroy();
    }
}
