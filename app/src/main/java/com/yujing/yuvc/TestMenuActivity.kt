package com.yujing.yuvc

import com.yujing.base.JBaseActivity
import com.yujing.yuvc.databinding.ActivityTestMenuBinding

/**
 * 新功能测试入口：仅菜单，各按钮进入对应测试页。
 */
class TestMenuActivity : JBaseActivity<ActivityTestMenuBinding?>(R.layout.activity_test_menu) {
    override fun init() {
        binding!!.btBack.setOnClickListener({ v -> finish() })
        binding!!.btTest01.setOnClickListener({ v -> startActivity(TestActivity01::class.java) })
        binding!!.btTest02.setOnClickListener({ v -> startActivity(TestActivity02::class.java) })
        binding!!.btTest03.setOnClickListener({ v -> startActivity(TestActivity03::class.java) })
        binding!!.btTest04.setOnClickListener({ v -> startActivity(TestActivity04::class.java) })
        binding!!.btUsbCamera.setOnClickListener({ v -> startActivity(UsbCameraActivity::class.java) })
    }
}