package com.serenegiant.dialog;

import android.os.Bundle;

import androidx.fragment.app.DialogFragment;

public abstract class DialogFragmentEx extends DialogFragment {
    protected static final String ARGS_KEY_REQUEST_CODE = "requestCode";
    protected static final String ARGS_KEY_ID_TITLE = "title";
    protected static final String ARGS_KEY_ID_MESSAGE = "message";
    protected static final String ARGS_KEY_TAG = "tag";

    @Override
    public void onSaveInstanceState(final Bundle outState) {
        super.onSaveInstanceState(outState);
        final Bundle args = getArguments();
        if (args != null) {
            outState.putAll(args);
        }
    }

    // 改名，不再和final系统方法重名
    protected Bundle checkArguments() throws IllegalStateException {
        final Bundle args = getArguments();
        if (args == null) {
            throw new IllegalStateException("Arguments不能为空");
        }
        return args;
    }
}
