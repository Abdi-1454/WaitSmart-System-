package com.example.waitsmart;

import android.app.Application;

public class MyApp extends Application {
    private static MyApp instance;
    private String currentUserRole = null;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
    }

    public static MyApp getInstance() {
        return instance;
    }

    public String getCurrentUserRole() {
        return currentUserRole;
    }

    public void setCurrentUserRole(String role) {
        this.currentUserRole = role;
    }
}

