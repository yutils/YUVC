package com.yujing.yuvc

import com.yujing.base.YBaseActivity
import com.yujing.yuvc.databinding.ActivityTestMenuBinding

/**
 * 新功能测试入口：仅菜单，各按钮进入对应测试页。
 */
class TestMenuActivity : YBaseActivity<ActivityTestMenuBinding>(R.layout.activity_test_menu) {
    override fun init() {
        binding.btBack.setOnClickListener { finish() }
        binding.btTest01.setOnClickListener { startActivity(TestActivity01::class.java) }
        binding.btTest02.setOnClickListener { startActivity(TestActivity02::class.java) }
        binding.btTest03.setOnClickListener { startActivity(TestActivity03::class.java) }
        binding.btTest04.setOnClickListener { startActivity(TestActivity04::class.java) }
    }
}