package com.yujing.yuvc

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.view.LayoutInflater
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.kotlinx.appUpdate.AppUpdate
import com.yujing.base.YBaseActivity
import com.yujing.utils.YPermissions.Companion.requestAll
import com.yujing.yuvc.UsbCameraActivity.Companion.launch
import com.yujing.yuvc.databinding.DialogSettingsBinding
import com.yujing.yuvc.databinding.MainBinding

class Main : YBaseActivity<MainBinding>(R.layout.main) {
    private var settingsDialog: AlertDialog? = null

    override fun init() {
        //申请权限
        requestAll(this)
        binding.llLogo.setOnClickListener { Toast.makeText(this, "版本：${AppUpdate.localVersionName(this@Main)}    作者：yujing  邮箱：3373217@qq.com  时间：2026年06月02日", Toast.LENGTH_SHORT).show() }
        binding.btUsb.setOnClickListener { launch(this@Main) }
        binding.btMore.setOnClickListener { startActivity(Intent(this@Main, MainActivityAutoOne::class.java)) }
        binding.btTest.setOnClickListener { startActivity(Intent(this@Main, TestMenuActivity::class.java)) }
        binding.btSettings.setOnClickListener { showSettingsDialog() }
        //退出
        binding.btExit.setOnClickListener { finishAffinity() }
        //更新地址
        AppUpdate.baseUrl = "http://apk.kotlinx.com:9999"
        AppUpdate.showCheckUpdateErrorToast = false
        val apk = AppUpdate()
        apk.checkAndUpdate(this)
    }

    /** 设置弹窗：控制插入USB摄像头时是否弹窗打开本APP（默认否） */
    private fun showSettingsDialog() {
        if (settingsDialog?.isShowing == true) return
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_settings, null, false)
        val b = DialogSettingsBinding.bind(view)
        b.swUsbAttachLaunch.isChecked = isUsbAttachLaunchEnabled()
        b.swUsbAttachLaunch.setOnCheckedChangeListener { _, checked ->
            setUsbAttachLaunchEnabled(checked)
            Toast.makeText(
                this,
                if (checked) "已开启：插入USB摄像头时弹窗本APP" else "已关闭：插入USB摄像头时弹窗本APP",
                Toast.LENGTH_SHORT
            ).show()
        }
        b.btClose.setOnClickListener { settingsDialog?.dismiss() }
        settingsDialog = AlertDialog.Builder(this)
            .setView(view)
            .setCancelable(true)
            .create()
        settingsDialog?.show()
    }

    private fun usbAttachLauncherComponent(): ComponentName =
        ComponentName(this, "com.yujing.yuvc.UsbCameraAttachLauncher")

    private fun isUsbAttachLaunchEnabled(): Boolean =
        packageManager.getComponentEnabledSetting(usbAttachLauncherComponent()) ==
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    private fun setUsbAttachLaunchEnabled(enabled: Boolean) {
        packageManager.setComponentEnabledSetting(
            usbAttachLauncherComponent(),
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP
        )
    }

    override fun onDestroy() {
        settingsDialog?.dismiss()
        settingsDialog = null
        super.onDestroy()
    }
}
