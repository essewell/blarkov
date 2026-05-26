package com.tarkov.mobile

import android.app.Application
import android.util.Log

/**
 * Application class for Tarkov Mobile.
 * Initializes global state and provides application context.
 */
class TarkovApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        Log.i("TarkovApplication", "Application initialized")
    }
}
