package com.yujing.yuvc

import android.content.Intent
import android.widget.Toast
import com.kotlinx.appUpdate.AppUpdate
import com.yujing.base.YBaseActivity
import com.yujing.utils.YPermissions.Companion.requestAll
import com.yujing.yuvc.UsbCameraActivity.Companion.launch
import com.yujing.yuvc.databinding.MainBinding

class Main : YBaseActivity<MainBinding>(R.layout.main) {
    override fun init() {
        //申请权限
        requestAll(this)
        binding.llLogo.setOnClickListener { Toast.makeText(this, "版本：${AppUpdate.localVersionName(this@Main)}    作者：yujing  邮箱：3373217@qq.com  时间：2026年06月02日", Toast.LENGTH_SHORT).show() }
        binding.btUsb.setOnClickListener { launch(this@Main) }
        binding.btMore.setOnClickListener { startActivity(Intent(this@Main, MainActivityAutoOne::class.java)) }
        binding.btTest.setOnClickListener { startActivity(Intent(this@Main, TestMenuActivity::class.java)) }
        //退出
        binding.btExit.setOnClickListener { finishAffinity() }
        //检查更新
        val appUpdate = AppUpdate()
        appUpdate.checkAndUpdate(this)
    }
}