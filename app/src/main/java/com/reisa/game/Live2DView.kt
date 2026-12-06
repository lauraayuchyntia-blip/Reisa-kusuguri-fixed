package com.reisa.game

import android.content.Context
import android.opengl.GLSurfaceView
import android.util.AttributeSet
import android.view.MotionEvent

class Live2DView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : GLSurfaceView(context, attrs) {

    private val renderer: Live2DRenderer

    var onTap: ((x: Float, y: Float) -> Unit)? = null

    init {
        // OpenGL ES 2.0 — required for Mali-G52 (Infinix Hot 9)
        setEGLContextClientVersion(2)

        // 8-bit RGBA + 16-bit depth, no stencil — compatible with all GLES2 devices
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)

        // Pass AssetManager directly — it's what the JNI needs
        renderer = Live2DRenderer(context.assets)
        setRenderer(renderer)

        // Continuous rendering (Live2D needs ~60fps for smooth animation)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    /** Call a motion by group name and variation index */
    fun playMotion(group: String, index: Int = 0) {
        queueEvent {
            renderer.startMotion(group, index)
        }
    }

    fun setAutoMode(enabled: Boolean) {
        renderer.autoMode = enabled
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            val x = event.x
            val y = event.y
            // Notify Kotlin UI layer
            onTap?.invoke(x, y)
            // Notify C++ layer (normalized 0..1)
            queueEvent {
                renderer.onTap(x / width.toFloat(), y / height.toFloat())
            }
        }
        return true
    }

    override fun onPause() {
        super.onPause()
        queueEvent { renderer.onPause() }
    }

    override fun onResume() {
        super.onResume()
        queueEvent { renderer.onResume() }
    }
}
