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
import com.yujing.utils.YUtils;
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
    int cameraId1 = -1;
    int cameraId2 = -1;

    private final Handler recordHandler = new Handler(Looper.getMainLooper());
    private final Map<Integer, Long> recordStartMs = new HashMap<>();
    private final Map<Integer, Runnable> recordTickTasks = new HashMap<>();
    private final Map<Integer, String> recordOutputPaths = new HashMap<>();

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
            cameraId1 = yuvc.getUsbDevice().get(0).getProductId();
            yuvc.add(cameraId1, binding.cameraSurfaceview1, data -> {
            });
            binding.btRestart1.setOnClickListener(v -> {
                if (yuvc.isRestarting(cameraId1)) return;
                yuvc.reStart(cameraId1);
            });
            binding.btStop1.setOnClickListener(v -> yuvc.onStop(cameraId1));
            binding.btRecord1.setOnClickListener(v -> onRecordButtonClick(cameraId1));
        } else {
            binding.btRecord1.setEnabled(false);
        }

        if (yuvc.getUsbDevice().size() > 1) {
            cameraId2 = yuvc.getUsbDevice().get(1).getProductId();
            yuvc.add(cameraId2, binding.cameraSurfaceview2, data -> {
            });
            binding.btRestart2.setOnClickListener(v -> {
                if (yuvc.isRestarting(cameraId2)) return;
                yuvc.reStart(cameraId2);
            });
            binding.btStop2.setOnClickListener(v -> yuvc.onStop(cameraId2));
            binding.btRecord2.setOnClickListener(v -> onRecordButtonClick(cameraId2));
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
    private void onRecordButtonClick(int cameraId) {
        if (yuvc.isRecording(cameraId) || yuvc.hasPendingRecording(cameraId)) {
            stopRecordAndSave(cameraId);
            return;
        }
        showRecordStartDialog(cameraId);
    }

    private void showRecordStartDialog(int cameraId) {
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
            beginRecording(cameraId, outFile.getAbsolutePath());
        });
        dialog.show();
    }

    private void beginRecording(int cameraId, String outputPath) {
        recordOutputPaths.put(cameraId, outputPath);
        YUVCRecordListener listener = new YUVCRecordListener() {
            @Override
            public void onStartRecording() {
                startRecordDurationUi(cameraId);
            }

            @Override
            public void onStopRecording(String path) {
                onRecordFinished(cameraId, path, null);
            }

            @Override
            public void onError(Exception e) {
                onRecordFinished(cameraId, null, e);
            }
        };
        boolean started = yuvc.startRecording(cameraId, outputPath, listener);
        setRecordButtonText(cameraId, "结束录制");
        if (!started) {
            startRecordDurationUi(cameraId);
            Toast.makeText(this, "等待摄像头就绪，连接后自动开始录制", Toast.LENGTH_SHORT).show();
        }
    }

    private void stopRecordAndSave(int cameraId) {
        boolean pending = yuvc.hasPendingRecording(cameraId);
        boolean recording = yuvc.isRecording(cameraId);
        yuvc.stopRecording(cameraId);
        if (pending && !recording) {
            onRecordFinished(cameraId, null, null);
            Toast.makeText(this, "已取消录制", Toast.LENGTH_SHORT).show();
        }
    }

    private void onRecordFinished(int cameraId, String outputPath, Exception error) {
        stopRecordDurationUi(cameraId);
        setRecordButtonText(cameraId, "录制视频");
        recordOutputPaths.remove(cameraId);
        if (error != null) {
            Toast.makeText(this, "录制失败：" + error.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        if (outputPath != null && !outputPath.isEmpty()) {
            Toast.makeText(this, "录制完成\n" + outputPath, Toast.LENGTH_LONG).show();
        }
    }

    private void startRecordDurationUi(int cameraId) {
        TextView tv = getRecordDurationView(cameraId);
        if (tv == null) return;
        stopRecordDurationUi(cameraId);
        recordStartMs.put(cameraId, SystemClock.elapsedRealtime());
        tv.setVisibility(View.VISIBLE);
        tv.setText("00:00");
        Runnable tick = new Runnable() {
            @Override
            public void run() {
                Long start = recordStartMs.get(cameraId);
                TextView durationView = getRecordDurationView(cameraId);
                if (start == null || durationView == null) return;
                if (!yuvc.isRecording(cameraId) && !yuvc.hasPendingRecording(cameraId)) {
                    return;
                }
                long sec = (SystemClock.elapsedRealtime() - start) / 1000;
                durationView.setText(YUVC.formatRecordDuration(sec));
                recordHandler.postDelayed(this, 1000);
            }
        };
        recordTickTasks.put(cameraId, tick);
        recordHandler.post(tick);
    }

    private void stopRecordDurationUi(int cameraId) {
        Runnable tick = recordTickTasks.remove(cameraId);
        if (tick != null) {
            recordHandler.removeCallbacks(tick);
        }
        recordStartMs.remove(cameraId);
        TextView tv = getRecordDurationView(cameraId);
        if (tv != null) {
            tv.setVisibility(View.GONE);
        }
    }

    private void setRecordButtonText(int cameraId, String text) {
        Button btn = getRecordButton(cameraId);
        if (btn != null) {
            btn.setText(text);
        }
    }

    private Button getRecordButton(int cameraId) {
        if (cameraId == cameraId1) {
            return binding.btRecord1;
        }
        if (cameraId == cameraId2) {
            return binding.btRecord2;
        }
        return null;
    }

    private TextView getRecordDurationView(int cameraId) {
        if (cameraId == cameraId1) {
            return binding.tvRecordTime1;
        }
        if (cameraId == cameraId2) {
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
