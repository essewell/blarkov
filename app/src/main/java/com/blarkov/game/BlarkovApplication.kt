package com.blarkov.game

import android.app.Application
import android.util.Log

/**
 * Application class for Blarkov.
 * Initializes global state and provides application context.
 */
class BlarkovApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        Log.i("BlarkovApplication", "Application initialized")
    }
}
