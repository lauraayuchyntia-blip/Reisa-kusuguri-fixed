package com.reisa.game

import android.content.res.AssetManager
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.util.Log
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class Live2DRenderer(private val assetManager: AssetManager) : GLSurfaceView.Renderer {

    private var appPtr: Long = 0L
    var autoMode: Boolean = false
    var tapCount: Int = 0
    private var paused = false
    private var surfaceWidth = 0
    private var surfaceHeight = 0

    companion object {
        private const val TAG = "Live2DRenderer"
        var libraryLoaded = false
        init {
            try {
                System.loadLibrary("live2d_jni")
                libraryLoaded = true
                android.util.Log.i(TAG, "live2d_jni library loaded OK")
            } catch (e: UnsatisfiedLinkError) {
                android.util.Log.e(TAG, "FATAL: live2d_jni .so not found: ${e.message}")
                // App continues — model won't render but won't crash
            }
        }
    }

    // ── JNI declarations ──────────────────────────────────────────────────────
    private external fun nativeInit(assetManager: AssetManager): Long
    private external fun nativeSurfaceCreated(ptr: Long)
    private external fun nativeSurfaceChanged(ptr: Long, width: Int, height: Int)
    private external fun nativeDrawFrame(ptr: Long)
    private external fun nativeStartMotion(ptr: Long, group: String, index: Int): Boolean
    private external fun nativeOnTap(ptr: Long, x: Float, y: Float)
    private external fun nativeRelease(ptr: Long)

    // ── GLSurfaceView.Renderer ────────────────────────────────────────────────
    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        Log.i(TAG, "onSurfaceCreated")
        GLES20.glClearColor(0f, 0f, 0f, 1f)

        // Release old context if any (surface recreated)
        if (appPtr != 0L) {
            try { nativeRelease(appPtr) } catch (e: Exception) {
                Log.w(TAG, "nativeRelease exception: ${e.message}")
            }
            appPtr = 0L
        }

        // Init Live2D — GL context is fully ready here
        if (!libraryLoaded) {
            Log.e(TAG, "Skipping nativeInit — library not loaded")
            return
        }
        try {
            appPtr = nativeInit(assetManager)
            if (appPtr == 0L) {
                Log.e(TAG, "nativeInit returned 0 — Live2D model failed to load")
            } else {
                Log.i(TAG, "nativeInit OK, ptr=$appPtr")
                nativeSurfaceCreated(appPtr)
            }
        } catch (e: UnsatisfiedLinkError) {
            Log.e(TAG, "JNI library not found: ${e.message}")
            appPtr = 0L
        } catch (e: Exception) {
            Log.e(TAG, "nativeInit exception: ${e.message}")
            appPtr = 0L
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        Log.i(TAG, "onSurfaceChanged: ${width}x${height}")
        surfaceWidth = width
        surfaceHeight = height
        GLES20.glViewport(0, 0, width, height)
        if (appPtr != 0L) {
            nativeSurfaceChanged(appPtr, width, height)
        }
    }

    override fun onDrawFrame(gl: GL10?) {
        if (paused) return

        // Clear with black background
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        if (appPtr == 0L) return
        nativeDrawFrame(appPtr)
    }

    // ── Public API (called from GL thread via queueEvent) ────────────────────
    fun startMotion(group: String, index: Int) {
        if (appPtr != 0L) {
            val ok = nativeStartMotion(appPtr, group, index)
            Log.d(TAG, "startMotion $group[$index] -> $ok")
        }
    }

    fun onTap(x: Float, y: Float) {
        if (appPtr != 0L) {
            nativeOnTap(appPtr, x, y)
            tapCount++
        }
    }

    fun onPause()  { paused = true }
    fun onResume() { paused = false }

    fun release() {
        if (appPtr != 0L) {
            nativeRelease(appPtr)
            appPtr = 0L
        }
    }
}
