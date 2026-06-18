package com.yujing.yuvc;


import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import com.yujing.base.YBaseActivity;
import com.yujing.utils.YDelay;
import com.yujing.utils.YUtils;
import com.yujing.uvc.Assembly;
import com.yujing.uvc.CameraKey;
import com.yujing.uvc.RecordDirOption;
import com.yujing.uvc.SegmentedRecordListener;
import com.yujing.uvc.SegmentedRecordSession;
import com.yujing.uvc.YUVC;
import com.yujing.yuvc.databinding.ActivityMain2Binding;
import com.yujing.yuvc.utils.RecordDialogHelper;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import kotlin.Unit;


public class MainActivityAutoTwo extends YBaseActivity<ActivityMain2Binding> {
    YUVC yuvc = null;
    CameraKey key1 = null;
    CameraKey key2 = null;

    private final Handler recordHandler = new Handler(Looper.getMainLooper());
    private final Map<CameraKey, Long> recordStartMs = new HashMap<>();
    private final Map<CameraKey, Runnable> recordTickTasks = new HashMap<>();
    private final Map<CameraKey, SegmentedRecordSession> recordSessions = new HashMap<>();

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
            key1 = CameraKey.from(yuvc.getUsbDevice().get(0));

            yuvc.add(key1, binding.cameraSurfaceview1, null, null, null);
            binding.btRestart1.setOnClickListener(v -> yuvc.reStart(key1));
            binding.btStop1.setOnClickListener(v -> yuvc.onStop(key1));
            binding.btRecord1.setOnClickListener(v -> onRecordButtonClick(key1));
        } else {
            binding.btRecord1.setEnabled(false);
        }

        if (yuvc.getUsbDevice().size() > 1) {
            key2 = CameraKey.from(yuvc.getUsbDevice().get(1));
            yuvc.add(key2, binding.cameraSurfaceview2, null, null, null);
            binding.btRestart2.setOnClickListener(v -> yuvc.reStart(key2));
            binding.btStop2.setOnClickListener(v -> yuvc.onStop(key2));
            binding.btRecord2.setOnClickListener(v -> onRecordButtonClick(key2));
        } else {
            binding.btRecord2.setEnabled(false);
        }

        binding.tv1.setText("摄像头列表\n");
        for (int i = 0; i < yuvc.getUsbDevice().size(); i++) {
            android.hardware.usb.UsbDevice item = yuvc.getUsbDevice().get(i);
            binding.tv1.setText(binding.tv1.getText().toString() + "摄像头：" + (i + 1) + " 供应商ID：" + item.getVendorId() + " 设备ID：" + item.getProductId() + " 驱动名称：" + item.getDeviceName() + (i < yuvc.getUsbDevice().size() - 1 ? "\n" : ""));
        }

        yuvc.autoRestart();

        YDelay.run(1000 * 10, () -> {
            for (Assembly item : yuvc.getAssemblies())
                if (!item.runSuccess && !item.stoppedByUser) Toast.makeText(this, "摄像头启动失败", Toast.LENGTH_LONG).show();
        });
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

    private void onRecordButtonClick(CameraKey key) {
        SegmentedRecordSession session = recordSessions.get(key);
        if (session != null && session.isActive()) {
            stopRecordAndSave(key);
            return;
        }
        showRecordStartDialog(key);
    }

    private void showRecordStartDialog(CameraKey key) {
        RecordDialogHelper.INSTANCE.show(this, YUVC.defaultVideoFileName(), result -> {
            yuvc.setRecordAudioEnabled(result.getRecordAudio());
            startSegmentedRecording(key, result.getDirectory(), result.getFileName(), result.getSegmentMinutes());
            return Unit.INSTANCE;
        });
    }

    private void startSegmentedRecording(CameraKey key, RecordDirOption dirOpt, String baseName, int segmentMinutes) {
        if (YUVC.buildSegmentedRecordFile(dirOpt.getDirectory(), baseName, 1) == null) {
            Toast.makeText(this, "无法创建文件", Toast.LENGTH_SHORT).show();
            return;
        }
        SegmentedRecordSession session = SegmentedRecordSession.start(
                recordHandler,
                yuvc,
                key,
                dirOpt.getDirectory(),
                baseName,
                segmentMinutes,
                new SegmentedRecordListener() {
                    @Override
                    public void onRecordingStarted() {
                        startRecordDurationUi(key);
                        setRecordButtonText(key, "结束录制");
                        Toast.makeText(MainActivityAutoTwo.this,
                                "开始录制，每 " + segmentMinutes + " 分钟自动分段", Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onSegmentStarted(int segmentIndex, String outputPath) {
                    }

                    @Override
                    public void onSegmentSaved(int segmentIndex, String outputPath) {
                    }

                    @Override
                    public void onRecordingStopped(java.util.List<String> savedSegments) {
                        onRecordFinished(key, savedSegments, null);
                    }

                    @Override
                    public void onError(Exception e) {
                        onRecordFinished(key, null, e);
                    }
                }
        );
        recordSessions.put(key, session);
        setRecordButtonText(key, "结束录制");
        startRecordDurationUi(key);
    }

    private void stopRecordAndSave(CameraKey key) {
        SegmentedRecordSession session = recordSessions.get(key);
        if (session != null) {
            session.stop();
        }
    }

    private void onRecordFinished(CameraKey key, java.util.List<String> savedSegments, Exception error) {
        stopRecordDurationUi(key);
        setRecordButtonText(key, "录制视频");
        recordSessions.remove(key);
        if (error != null) {
            Toast.makeText(this, "录制失败：" + error.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        if (savedSegments != null && !savedSegments.isEmpty()) {
            StringBuilder sb = new StringBuilder("已保存：");
            for (int i = 0; i < savedSegments.size(); i++) {
                File f = new File(savedSegments.get(i));
                sb.append(f.getName());
                if (i < savedSegments.size() - 1) sb.append("\n");
            }
            Toast.makeText(this, sb.toString(), Toast.LENGTH_LONG).show();
        }
    }

    private void startRecordDurationUi(CameraKey key) {
        TextView tv = getRecordDurationView(key);
        if (tv == null) return;
        stopRecordDurationUi(key);
        recordStartMs.put(key, SystemClock.elapsedRealtime());
        tv.setVisibility(View.VISIBLE);
        tv.setText("00:00");
        Runnable tick = new Runnable() {
            @Override
            public void run() {
                Long start = recordStartMs.get(key);
                TextView durationView = getRecordDurationView(key);
                if (start == null || durationView == null) return;
                SegmentedRecordSession session = recordSessions.get(key);
                if (session == null || !session.isActive()) {
                    return;
                }
                long sec = (SystemClock.elapsedRealtime() - start) / 1000;
                durationView.setText(YUVC.formatRecordDuration(sec));
                recordHandler.postDelayed(this, 1000);
            }
        };
        recordTickTasks.put(key, tick);
        recordHandler.post(tick);
    }

    private void stopRecordDurationUi(CameraKey key) {
        Runnable tick = recordTickTasks.remove(key);
        if (tick != null) {
            recordHandler.removeCallbacks(tick);
        }
        recordStartMs.remove(key);
        TextView tv = getRecordDurationView(key);
        if (tv != null) {
            tv.setVisibility(android.view.View.GONE);
        }
    }

    private void setRecordButtonText(CameraKey key, String text) {
        Button btn = getRecordButton(key);
        if (btn != null) {
            btn.setText(text);
        }
    }

    private Button getRecordButton(CameraKey key) {
        if (key.equals(key1)) {
            return binding.btRecord1;
        }
        if (key.equals(key2)) {
            return binding.btRecord2;
        }
        return null;
    }

    private TextView getRecordDurationView(CameraKey key) {
        if (key.equals(key1)) {
            return binding.tvRecordTime1;
        }
        if (key.equals(key2)) {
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
        recordHandler.removeCallbacksAndMessages(null);
        for (SegmentedRecordSession s : recordSessions.values()) {
            s.stop();
        }
        recordSessions.clear();
        yuvc.onDestroy();
        super.onDestroy();
    }
}
