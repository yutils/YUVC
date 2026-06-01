package com.yujing;

import android.app.Application;

import com.yujing.utils.YUtils;

public class App extends Application {
    private static volatile App INSTANCE;

    public static App getInstance() {
        if (INSTANCE == null) {
            synchronized (App.class) {
                if (INSTANCE == null) INSTANCE = new App();
            }
        }
        return INSTANCE;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        INSTANCE = this;
        YUtils.init(INSTANCE);
    }
}
