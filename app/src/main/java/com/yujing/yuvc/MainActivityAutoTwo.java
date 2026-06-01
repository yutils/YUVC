package com.yujing.yuvc;


import android.hardware.usb.UsbDevice;
import android.widget.Toast;

import com.yujing.base.JBaseActivity;
import com.yujing.utils.YDelay;
import com.yujing.utils.YToast;
import com.yujing.uvc.Assembly;
import com.yujing.uvc.YUVC;
import com.yujing.yuvc.databinding.ActivityMain4Binding;


public class MainActivityAutoTwo extends JBaseActivity<ActivityMain4Binding> {
    YUVC yuvc = null;

    public MainActivityAutoTwo() {
        super(R.layout.activity_main4);
    }

    @Override
    protected void init() {
        yuvc = new YUVC(this);
        binding.tv1.setText("摄像头列表");

        //跳转
        binding.btNew.setOnClickListener(v -> {
            yuvc.onStop();
            finish();
        });

        if (!yuvc.getUsbDevice().isEmpty()) {
            int id = yuvc.getUsbDevice().get(0).getProductId();
            yuvc.setListener(id, 640, 480, bitmap -> {
                YToast.show("bitmap:Height=" + bitmap.getHeight() + "，Width=" + bitmap.getWidth());
            });
            binding.btAdd1.setOnClickListener(v -> {
                yuvc.add(id, binding.cameraSurfaceview1, data -> {

                });
                yuvc.onStart();
            });
            binding.btRemove1.setOnClickListener(v -> yuvc.remove(id));
        }

        if (yuvc.getUsbDevice().size() > 1) {
            int id = yuvc.getUsbDevice().get(1).getProductId();
            binding.btAdd2.setOnClickListener(v -> {
                yuvc.add(id, binding.cameraSurfaceview2, data -> {

                });
                yuvc.onStart();
            });
            binding.btRemove2.setOnClickListener(v -> yuvc.remove(id));
        }

        for (int i = 0; i < yuvc.getUsbDevice().size(); i++) {
            UsbDevice item = yuvc.getUsbDevice().get(i);
            binding.tv2.setText(binding.tv2.getText().toString() + "摄像头：" + (i + 1) + " 供应商ID：" + item.getVendorId() + " 设备ID：" + item.getProductId() + " 驱动名称：" + item.getDeviceName() + "\n");
        }

        //3秒后检查摄像头，没启动成功就重启
        yuvc.autoRestart();

        //10秒后，检查状况
        YDelay.run(1000 * 10, () -> {
            for (Assembly item : yuvc.getAssemblies())
                if (!item.runSuccess) Toast.makeText(this, "摄像头启动失败", Toast.LENGTH_LONG).show();
        });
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