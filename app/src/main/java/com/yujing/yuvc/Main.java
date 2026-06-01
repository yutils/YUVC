package com.yujing.yuvc;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import com.yujing.utils.YPermissions;

public class Main extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.main);
        //申请权限
        YPermissions.Companion.requestAll(this);
        findViewById(R.id.bt3).setOnClickListener(v -> startActivity(new Intent(Main.this, MainActivityAutoOne.class)));
        //退出
        findViewById(R.id.bt_exit).setOnClickListener(v -> finish());
    }
}