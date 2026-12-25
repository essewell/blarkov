package com.blarkov.game

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.util.Log
import com.blarkov.game.audio.AudioEngine

/**
 * Application class for Blarkov.
 * Initializes global state and provides application context.
 */
class BlarkovApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        Log.i("BlarkovApplication", "Application initialized")
        // Sound plays while any activity is visible and stops when the last one goes.
        val audio = AudioEngine.get(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private var started = 0
            override fun onActivityStarted(activity: Activity) { if (started++ == 0) audio.setForeground(true) }
            override fun onActivityStopped(activity: Activity) { if (--started <= 0) { started = 0; audio.setForeground(false) } }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }
}
