package com.yujing.base;

import androidx.databinding.ViewDataBinding;

import com.yujing.utils.YPermissions;
import com.yujing.utils.YUtils;

/**
 * 基础activity
 *
 * @param <B> ViewDataBinding
 * @author yujing 3373217@qq.com 2026年06月02日
 */
/*
用法：
class MainActivity : KBaseActivity<ActivityMainBinding>() {
    override fun getLayoutId(): Int {
        return R.layout.activity_main
    }
    override fun init() {}
    override fun onEvent(rxBusMessage: YMessage<*>?) {}
}
 */
public abstract class JBaseActivity<B extends ViewDataBinding> extends YBaseActivity<B> {
    protected B binding;

    public JBaseActivity(int layout) {
        super(layout);
    }

    @Override
    public void initBefore() {
        YUtils.setFullScreen(this, true);
        YUtils.setImmersive(this, true);
        YPermissions.Companion.requestAll(this);
        binding = getBinding();
    }

    /**
     * 窗口焦点改变监听
     */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            YUtils.setFullScreen(this, true);
            YUtils.setImmersive(this, true);
        }
    }
}
