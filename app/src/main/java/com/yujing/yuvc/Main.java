package com.yujing.yuvc;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.yujing.utils.YPermissions;

public class Main extends AppCompatActivity {

    @SuppressLint("MissingInflatedId")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.main);
        //申请权限
        YPermissions.Companion.requestAll(this);
        findViewById(R.id.bt3).setOnClickListener(v -> startActivity(new Intent(Main.this, MainActivityAutoOne.class)));
        findViewById(R.id.bt_test).setOnClickListener(v -> startActivity(new Intent(Main.this, TestMenuActivity.class)));
        //退出
        findViewById(R.id.bt_exit).setOnClickListener(v -> finishAffinity());
        findViewById(R.id.ll_logo).setOnClickListener(v -> Toast.makeText(this, "版本：1.0.6   作者：yujing  邮箱：3373217@qq.com  时间：2026年06月02日", Toast.LENGTH_SHORT).show());
    }
}