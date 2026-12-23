package com.ishar.scrolling

import android.app.Application

// Crash app berulang -> safe mode (Fase 4 item 2). Handler mencatat
// lalu meneruskan ke handler bawaan: app tetap crash seperti biasa,
// start berikut yang masuk mode aman.
class ScrollingApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val store = SafeModeStore(this)
        if (store.recentAppCrashCount() >= CrashWindow.MAX_CRASHES) {
            store.enterSafeMode()
        }
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { store.recordAppCrash(System.currentTimeMillis()) }
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }
}
