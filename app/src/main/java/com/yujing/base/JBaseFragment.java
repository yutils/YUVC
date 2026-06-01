package com.yujing.base;

import androidx.databinding.ViewDataBinding;

/**
 * Fragment 基类
 *
 * @param <B> ViewDataBinding
 * @author yujing 2020年3月16日11:17:30
 */
/*
class Fragment1 :BaseFragment<Fragment1Binding>(){
    override fun getLayoutId(): Int {
        return R.layout.fragment_1
    }
    override fun init() {
    }
    override fun onEvent(rxBusMessage: YMessage<*>?) {}
}
 */

public abstract class JBaseFragment<B extends ViewDataBinding> extends YBaseFragment<B> {
    protected B binding;

    public JBaseFragment(int layout) {
        super(layout);
    }

    @Override
    public void initBefore() {
        binding = getBinding();
    }
}

