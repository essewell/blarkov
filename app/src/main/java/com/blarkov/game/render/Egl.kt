package com.blarkov.game.render

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.view.Surface

/**
 * The GL context of the game thread. It outlives the window surface: while the app is in the background the context stays
 * current on a 1x1 buffer, so textures survive and resuming is instant. If the driver drops the context anyway,
 * [swap] says so and the owner builds a new one.
 */
class Egl {
    private val display: EGLDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private val config: EGLConfig
    private val context: EGLContext
    private val idle: EGLSurface
    private var window: EGLSurface = EGL14.EGL_NO_SURFACE

    init {
        val v = IntArray(2)
        check(EGL14.eglInitialize(display, v, 0, v, 1)) { "no EGL display" }
        val want = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_NONE,
        )
        val found = arrayOfNulls<EGLConfig>(1)
        val n = IntArray(1)
        check(EGL14.eglChooseConfig(display, want, 0, found, 0, 1, n, 0) && n[0] > 0) { "no OpenGL ES 3 config" }
        config = found[0] ?: error("no OpenGL ES 3 config")
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        check(context != EGL14.EGL_NO_CONTEXT) { "no OpenGL ES 3 context: ${error()}" }
        idle = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(display, idle, idle, context)) { "cannot use the context: ${error()}" }
    }

    /** Draws to [surface] from now on. False when the surface is already gone or the context is lost. */
    fun attach(surface: Surface): Boolean {
        detach()
        window = EGL14.eglCreateWindowSurface(display, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
        if (window == EGL14.EGL_NO_SURFACE || !EGL14.eglMakeCurrent(display, window, window, context)) { detach(); return false }
        EGL14.eglSwapInterval(display, 1)
        return true
    }

    fun detach() {
        EGL14.eglMakeCurrent(display, idle, idle, context)
        if (window != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, window)
        window = EGL14.EGL_NO_SURFACE
    }

    /** Shows the frame. Returns [EGL14.EGL_SUCCESS] or the EGL error. */
    fun swap(): Int = if (EGL14.eglSwapBuffers(display, window)) EGL14.EGL_SUCCESS else EGL14.eglGetError()

    fun release() {
        detach()
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, idle)
        EGL14.eglDestroyContext(display, context)
        EGL14.eglReleaseThread()
    }

    private fun error() = "0x" + EGL14.eglGetError().toString(16)
}
