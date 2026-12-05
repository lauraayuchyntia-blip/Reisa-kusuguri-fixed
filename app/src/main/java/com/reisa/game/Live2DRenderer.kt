package com.reisa.game

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class Live2DRenderer(private val context: Context) : GLSurfaceView.Renderer {

    private var appPtr: Long = 0
    var autoMode: Boolean = false
    var tapCount: Int = 0
    private var paused = false

    companion object {
        init {
            System.loadLibrary("live2d_jni")
        }
    }

    // Native JNI calls
    private external fun nativeInit(assetManager: android.content.res.AssetManager): Long
    private external fun nativeSurfaceCreated(ptr: Long)
    private external fun nativeSurfaceChanged(ptr: Long, width: Int, height: Int)
    private external fun nativeDrawFrame(ptr: Long)
    private external fun nativeStartMotion(ptr: Long, group: String, index: Int): Boolean
    private external fun nativeOnTap(ptr: Long, x: Float, y: Float)
    private external fun nativeRelease(ptr: Long)

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        appPtr = nativeInit(context.assets)
        nativeSurfaceCreated(appPtr)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        if (appPtr != 0L) nativeSurfaceChanged(appPtr, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        if (paused || appPtr == 0L) return
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        nativeDrawFrame(appPtr)
    }

    fun startMotion(group: String, index: Int) {
        if (appPtr != 0L) nativeStartMotion(appPtr, group, index)
    }

    fun onTap(x: Float, y: Float) {
        if (appPtr != 0L) {
            nativeOnTap(appPtr, x, y)
            tapCount++
        }
    }

    fun onPause() { paused = true }
    fun onResume() { paused = false }

    fun release() {
        if (appPtr != 0L) {
            nativeRelease(appPtr)
            appPtr = 0L
        }
    }
}
