package com.yujing.yuvc;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.kotlinx.appUpdate.AppUpdate;
import com.yujing.utils.YPermissions;
import com.yujing.yuvc.databinding.MainBinding;

public class Main extends AppCompatActivity {

    @SuppressLint("MissingInflatedId")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        MainBinding binding = MainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        //申请权限
        YPermissions.Companion.requestAll(this);
        binding.llLogo.setOnClickListener(v -> Toast.makeText(this, "版本：1.0.6   作者：yujing  邮箱：3373217@qq.com  时间：2026年06月02日", Toast.LENGTH_SHORT).show());
        binding.btUsb.setOnClickListener(v -> startActivity(new Intent(Main.this, UsbCameraActivity.class)));
        binding.btMore.setOnClickListener(v -> startActivity(new Intent(Main.this, MainActivityAutoOne.class)));
        binding.btTest.setOnClickListener(v -> startActivity(new Intent(Main.this, TestMenuActivity.class)));
        //退出
        binding.btExit.setOnClickListener(v -> finishAffinity());
        //检查更新
        AppUpdate appUpdate = new AppUpdate();
        appUpdate.checkAndUpdate(this);
    }
}