package com.yujing.yuvc;


import android.hardware.usb.UsbDevice;
import android.widget.Toast;

import com.yujing.base.JBaseActivity;
import com.yujing.utils.YDelay;
import com.yujing.uvc.Assembly;
import com.yujing.uvc.YUVC;
import com.yujing.yuvc.databinding.ActivityMain2Binding;


public class MainActivityAutoTwo extends JBaseActivity<ActivityMain2Binding> {
    YUVC yuvc = null;

    public MainActivityAutoTwo() {
        super(R.layout.activity_main2);
    }

    @Override
    protected void init() {
        yuvc = new YUVC(this);

        binding.btNew.setOnClickListener(v -> {
            yuvc.onStop();
            finish();
        });
        binding.btExit.setOnClickListener(v -> {
            yuvc.onStop();
            finishAffinity();
        });

        if (!yuvc.getUsbDevice().isEmpty()) {
            int id1 = yuvc.getUsbDevice().get(0).getProductId();
            yuvc.add(id1, binding.cameraSurfaceview1, data -> {
            });
            binding.btRestart1.setOnClickListener(v -> yuvc.reStart(id1));
            binding.btStop1.setOnClickListener(v -> yuvc.onStop(id1));
        }

        if (yuvc.getUsbDevice().size() > 1) {
            int id2 = yuvc.getUsbDevice().get(1).getProductId();
            yuvc.add(id2, binding.cameraSurfaceview2, data -> {
            });
            binding.btRestart2.setOnClickListener(v -> yuvc.reStart(id2));
            binding.btStop2.setOnClickListener(v -> yuvc.onStop(id2));
        }

        binding.tv1.setText("摄像头列表\n");
        for (int i = 0; i < yuvc.getUsbDevice().size(); i++) {
            UsbDevice item = yuvc.getUsbDevice().get(i);
            binding.tv1.setText(binding.tv1.getText().toString() + "摄像头：" + (i + 1) + " 供应商ID：" + item.getVendorId() + " 设备ID：" + item.getProductId() + " 驱动名称：" + item.getDeviceName() + (i < yuvc.getUsbDevice().size() - 1 ? "\n" : ""));
        }

        yuvc.autoRestart();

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
