package com.yujing.yuvc;


import android.app.AlertDialog;
import android.hardware.usb.UsbDevice;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.yujing.base.YBaseActivity;
import com.yujing.utils.YDelay;
import com.yujing.utils.YScreenUtil;
import com.yujing.uvc.Assembly;
import com.yujing.uvc.RecordDirOption;
import com.yujing.uvc.YUVC;
import com.yujing.uvc.YUVCRecordListener;
import com.yujing.yuvc.databinding.ActivityMain2Binding;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;


public class MainActivityAutoTwo extends YBaseActivity<ActivityMain2Binding> {
    YUVC yuvc = null;
    UsbDevice usbDevice1 = null;
    UsbDevice usbDevice2 = null;

    private final Handler recordHandler = new Handler(Looper.getMainLooper());
    private final Map<String, Long> recordStartMs = new HashMap<>();
    private final Map<String, Runnable> recordTickTasks = new HashMap<>();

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
        if (!yuvc.getUsbDevice().isEmpty()) {
            usbDevice1 = yuvc.getUsbDevice().get(0);
            assert usbDevice1 != null;
            yuvc.add(usbDevice1, binding.cameraSurfaceview1, data -> {
            });
            binding.btRestart1.setOnClickListener(v -> {
                if (yuvc.isRestarting(usbDevice1)) return;
                yuvc.reStart(usbDevice1);
            });
            binding.btStop1.setOnClickListener(v -> yuvc.onStop(usbDevice1));
            binding.btRecord1.setOnClickListener(v -> onRecordButtonClick(usbDevice1));
        } else {
            binding.btRecord1.setEnabled(false);
        }

        if (yuvc.getUsbDevice().size() > 1) {
            usbDevice2 = yuvc.getUsbDevice().get(1);
            assert usbDevice2 != null;
            yuvc.add(usbDevice2, binding.cameraSurfaceview2, data -> {
            });
            binding.btRestart2.setOnClickListener(v -> {
                if (yuvc.isRestarting(usbDevice2)) return;
                yuvc.reStart(usbDevice2);
            });
            binding.btStop2.setOnClickListener(v -> yuvc.onStop(usbDevice2));
            binding.btRecord2.setOnClickListener(v -> onRecordButtonClick(usbDevice2));
        } else {
            binding.btRecord2.setEnabled(false);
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
        applyImmersiveMode();
    }

    private void applyImmersiveMode() {
        YScreenUtil.setImmersive(this, true);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyImmersiveMode();
    }

    @Override
    public void onResume() {
        super.onResume();
        applyImmersiveMode();
    }

    private void onRecordButtonClick(int vId, int pId) {
        if (yuvc.isRecording(vId, pId) || yuvc.hasPendingRecording(vId, pId)) {
            stopRecordAndSave(vId, pId);
            return;
        }
        showRecordStartDialog(vId, pId);
    }

    private void onRecordButtonClick(UsbDevice usbDevice) {
        onRecordButtonClick(usbDevice.getVendorId(), usbDevice.getProductId());
    }

    private void showRecordStartDialog(int vId, int pId) {
        List<RecordDirOption> dirs = YUVC.getRecordDirectoryOptions(this);
        if (dirs.isEmpty()) {
            Toast.makeText(this, "没有可写的保存目录", Toast.LENGTH_SHORT).show();
            return;
        }
        View content = LayoutInflater.from(this).inflate(R.layout.dialog_record_save, null);
        Spinner spDir = content.findViewById(R.id.sp_dir);
        EditText etName = content.findViewById(R.id.et_file_name);
        etName.setText(YUVC.defaultVideoFileName());
        spDir.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, dirs));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(content)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        content.findViewById(R.id.bt_cancel).setOnClickListener(v -> dialog.dismiss());
        content.findViewById(R.id.bt_start).setOnClickListener(v -> {
            RecordDirOption option = (RecordDirOption) spDir.getSelectedItem();
            File outFile = YUVC.buildRecordFile(option.directory, etName.getText().toString());
            if (outFile == null) {
                Toast.makeText(this, "无法创建保存文件", Toast.LENGTH_SHORT).show();
                return;
            }
            dialog.dismiss();
            beginRecording(vId, pId, outFile.getAbsolutePath());
        });
        dialog.show();
    }

    private void beginRecording(int vId, int pId, String outputPath) {
        YUVCRecordListener listener = new YUVCRecordListener() {
            @Override
            public void onStartRecording() {
                startRecordDurationUi(vId, pId);
            }

            @Override
            public void onStopRecording(String path) {
                onRecordFinished(vId, pId, path, null);
            }

            @Override
            public void onError(Exception e) {
                onRecordFinished(vId, pId, null, e);
            }
        };
        boolean started = yuvc.startRecording(vId, pId, outputPath, listener);
        setRecordButtonText(vId, pId, "结束录制");
        if (!started) {
            startRecordDurationUi(vId, pId);
            Toast.makeText(this, "等待摄像头就绪，连接后自动开始录制", Toast.LENGTH_SHORT).show();
        }
    }

    private void stopRecordAndSave(int vId, int pId) {
        boolean pending = yuvc.hasPendingRecording(vId, pId);
        boolean recording = yuvc.isRecording(vId, pId);
        yuvc.stopRecording(vId, pId);
        if (pending && !recording) {
            onRecordFinished(vId, pId, null, null);
            Toast.makeText(this, "已取消录制", Toast.LENGTH_SHORT).show();
        }
    }

    private void onRecordFinished(int vId, int pId, String outputPath, Exception error) {
        stopRecordDurationUi(vId, pId);
        setRecordButtonText(vId, pId, "录制视频");
        if (error != null) {
            Toast.makeText(this, "录制失败：" + error.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        if (outputPath != null && !outputPath.isEmpty()) {
            Toast.makeText(this, "录制完成\n" + outputPath, Toast.LENGTH_LONG).show();
        }
    }

    private void startRecordDurationUi(int vId, int pId) {
        TextView tv = getRecordDurationView(vId, pId);
        if (tv == null) return;
        stopRecordDurationUi(vId, pId);
        recordStartMs.put("" + vId + pId, SystemClock.elapsedRealtime());
        tv.setVisibility(View.VISIBLE);
        tv.setText("00:00");
        Runnable tick = new Runnable() {
            @Override
            public void run() {
                Long start = recordStartMs.get("" + vId + pId);
                TextView durationView = getRecordDurationView(vId, pId);
                if (start == null || durationView == null) return;
                if (!yuvc.isRecording(vId, pId) && !yuvc.hasPendingRecording(vId, pId)) {
                    return;
                }
                long sec = (SystemClock.elapsedRealtime() - start) / 1000;
                durationView.setText(YUVC.formatRecordDuration(sec));
                recordHandler.postDelayed(this, 1000);
            }
        };
        recordTickTasks.put("" + vId + pId, tick);
        recordHandler.post(tick);
    }

    private void stopRecordDurationUi(int vId, int pId) {
        Runnable tick = recordTickTasks.remove("" + vId + pId);
        if (tick != null) {
            recordHandler.removeCallbacks(tick);
        }
        TextView tv = getRecordDurationView(vId, pId);
        if (tv != null) {
            tv.setVisibility(View.GONE);
        }
    }

    private void setRecordButtonText(int vId, int pId, String text) {
        Button btn = getRecordButton(vId, pId);
        if (btn != null) {
            btn.setText(text);
        }
    }

    private Button getRecordButton(int vId, int pId) {
        if (vId == usbDevice1.getVendorId() && pId == usbDevice1.getProductId()) {
            return binding.btRecord1;
        }
        if (vId == usbDevice2.getVendorId() && pId == usbDevice2.getProductId()) {
            return binding.btRecord2;
        }
        return null;
    }

    private TextView getRecordDurationView(int vId, int pId) {
        if (vId == usbDevice1.getVendorId() && pId == usbDevice1.getProductId()) {
            return binding.tvRecordTime1;
        }
        if (vId == usbDevice2.getVendorId() && pId == usbDevice2.getProductId()) {
            return binding.tvRecordTime2;
        }
        return null;
    }

    @Override
    public void onStart() {
        super.onStart();
        yuvc.onStart();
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
        recordHandler.removeCallbacksAndMessages(null);
        yuvc.onDestroy();
        super.onDestroy();
    }
}
