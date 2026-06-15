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

import androidx.annotation.NonNull;

import com.yujing.base.YBaseActivity;
import com.yujing.utils.YScreenUtil;
import com.yujing.uvc.Assembly;
import com.yujing.uvc.RecordDirOption;
import com.yujing.uvc.SegmentedRecordListener;
import com.yujing.uvc.SegmentedRecordSession;
import com.yujing.uvc.YUVC;
import com.yujing.yuvc.databinding.ActivityMain2Binding;

import java.io.File;
import java.util.ArrayList;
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
    private final Map<String, SegmentedRecordSession> segmentedSessions = new HashMap<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable startupCheckRunnable;
    private static final long STARTUP_CHECK_DELAY_MS = 10_000L;

    /**
     * 录制弹窗
     */
    AlertDialog dialog;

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
        scheduleStartupCheck();
        applyImmersiveMode();
    }

    /**
     * 启动检查
     */
    private void scheduleStartupCheck() {
        cancelStartupCheck();
        startupCheckRunnable = () -> {
            if (isFinishing() || isDestroyed() || yuvc == null) return;
            for (Assembly item : yuvc.getAssemblies()) {
                if (item.isOnPause) continue;
                if (isAssemblyStarted(item)) continue;
                Toast.makeText(this, "摄像头启动失败", Toast.LENGTH_LONG).show();
                return;
            }
        };
        mainHandler.postDelayed(startupCheckRunnable, STARTUP_CHECK_DELAY_MS);
    }

    /**
     * 取消启动检查
     */
    private void cancelStartupCheck() {
        if (startupCheckRunnable != null) {
            mainHandler.removeCallbacks(startupCheckRunnable);
            startupCheckRunnable = null;
        }
    }

    private boolean isAssemblyStarted(Assembly item) {
        return item.runSuccess
                || yuvc.isPreviewing(item.vendorId, item.pId)
                || yuvc.isOpened(item.vendorId, item.pId);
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
        if (dialog != null && dialog.isShowing()) return;
        String key = recordKey(vId, pId);
        SegmentedRecordSession session = segmentedSessions.get(key);
        if (session != null && session.isActive()) {
            stopSegmentedRecording(vId, pId);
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
        Spinner spSegmentMinutes = content.findViewById(R.id.sp_segment_minutes);
        EditText etName = content.findViewById(R.id.et_file_name);
        etName.setText(YUVC.defaultVideoFileName());
        spDir.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, dirs));
        SegmentedRecordSession.bindSegmentMinuteSpinner(spSegmentMinutes, this);

        dialog = new AlertDialog.Builder(this)
                .setView(content)
                .create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        content.findViewById(R.id.bt_cancel).setOnClickListener(v -> dialog.dismiss());
        content.findViewById(R.id.bt_start).setOnClickListener(v -> {
            RecordDirOption option = (RecordDirOption) spDir.getSelectedItem();
            String baseName = etName.getText().toString();
            int segmentMinutes = SegmentedRecordSession.readSegmentMinutes(spSegmentMinutes);
            if (YUVC.buildSegmentedRecordFile(option.directory, baseName, 1) == null) {
                Toast.makeText(this, "无法创建保存文件", Toast.LENGTH_SHORT).show();
                return;
            }
            dialog.dismiss();
            beginSegmentedRecording(vId, pId, option.directory, baseName, segmentMinutes);
        });
        dialog.show();
    }

    private void beginSegmentedRecording(int vId, int pId, File directory, String baseFileName, int segmentMinutes) {
        String key = recordKey(vId, pId);
        SegmentedRecordSession session = SegmentedRecordSession.start(
                recordHandler,
                yuvc,
                vId,
                pId,
                directory,
                baseFileName,
                segmentMinutes,
                new SegmentedRecordListener() {
                    @Override
                    public void onRecordingStarted() {
                        startRecordDurationUi(vId, pId);
                        Toast.makeText(
                                MainActivityAutoTwo.this,
                                "开始录制，每 " + segmentMinutes + " 分钟自动分段",
                                Toast.LENGTH_SHORT
                        ).show();
                    }

                    @Override
                    public void onSegmentStarted(int segmentIndex, @NonNull String outputPath) {
                    }

                    @Override
                    public void onSegmentSaved(int segmentIndex, @NonNull String outputPath) {
                    }

                    @Override
                    public void onRecordingStopped(@NonNull List<String> savedSegments) {
                        onSegmentedRecordFinished(vId, pId, savedSegments, null);
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        onSegmentedRecordFinished(vId, pId, new ArrayList<>(), e);
                    }
                }
        );
        segmentedSessions.put(key, session);
        setRecordButtonText(vId, pId, "结束录制");
    }

    private void stopSegmentedRecording(int vId, int pId) {
        SegmentedRecordSession session = segmentedSessions.get(recordKey(vId, pId));
        if (session != null) {
            session.stop();
        }
    }

    private void onSegmentedRecordFinished(int vId, int pId, List<String> savedSegments, Exception error) {
        segmentedSessions.remove(recordKey(vId, pId));
        stopRecordDurationUi(vId, pId);
        setRecordButtonText(vId, pId, "录制视频");
        if (error != null) {
            Toast.makeText(this, "录制失败：" + error.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        if (savedSegments == null || savedSegments.isEmpty()) {
            Toast.makeText(this, "录制已结束", Toast.LENGTH_SHORT).show();
            return;
        }
        StringBuilder msg = new StringBuilder();
        if (savedSegments.size() == 1) {
            msg.append("已保存：").append(new File(savedSegments.get(0)).getName());
        } else {
            msg.append("已保存 ").append(savedSegments.size()).append(" 个文件：\n");
            for (String path : savedSegments) {
                msg.append(new File(path).getName()).append("\n");
            }
        }
        Toast.makeText(this, msg.toString().trim(), Toast.LENGTH_LONG).show();
    }

    private void startRecordDurationUi(int vId, int pId) {
        TextView tv = getRecordDurationView(vId, pId);
        if (tv == null) return;
        stopRecordDurationUi(vId, pId);
        recordStartMs.put(recordKey(vId, pId), SystemClock.elapsedRealtime());
        tv.setVisibility(View.VISIBLE);
        tv.setText("00:00");
        Runnable tick = new Runnable() {
            @Override
            public void run() {
                String key = recordKey(vId, pId);
                Long start = recordStartMs.get(key);
                TextView durationView = getRecordDurationView(vId, pId);
                SegmentedRecordSession session = segmentedSessions.get(key);
                if (start == null || durationView == null) return;
                if (session == null || !session.isActive()) {
                    return;
                }
                long sec = (SystemClock.elapsedRealtime() - start) / 1000;
                durationView.setText(YUVC.formatRecordDuration(sec));
                recordHandler.postDelayed(this, 1000);
            }
        };
        recordTickTasks.put(recordKey(vId, pId), tick);
        recordHandler.post(tick);
    }

    private void stopRecordDurationUi(int vId, int pId) {
        Runnable tick = recordTickTasks.remove(recordKey(vId, pId));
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

    private String recordKey(int vId, int pId) {
        return vId + "_" + pId;
    }

    private Button getRecordButton(int vId, int pId) {
        if (usbDevice1 != null && vId == usbDevice1.getVendorId() && pId == usbDevice1.getProductId()) {
            return binding.btRecord1;
        }
        if (usbDevice2 != null && vId == usbDevice2.getVendorId() && pId == usbDevice2.getProductId()) {
            return binding.btRecord2;
        }
        return null;
    }

    private TextView getRecordDurationView(int vId, int pId) {
        if (usbDevice1 != null && vId == usbDevice1.getVendorId() && pId == usbDevice1.getProductId()) {
            return binding.tvRecordTime1;
        }
        if (usbDevice2 != null && vId == usbDevice2.getVendorId() && pId == usbDevice2.getProductId()) {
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
        cancelStartupCheck();
        for (SegmentedRecordSession session : segmentedSessions.values()) {
            session.stop();
        }
        segmentedSessions.clear();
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
        if (dialog != null) dialog.dismiss();
        super.finish();
    }

    @Override
    public void onDestroy() {
        cancelStartupCheck();
        recordHandler.removeCallbacksAndMessages(null);
        for (SegmentedRecordSession session : segmentedSessions.values()) {
            session.stop();
        }
        segmentedSessions.clear();
        yuvc.onDestroy();
        super.onDestroy();
    }
}
