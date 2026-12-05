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

    var onMotionFinished: (() -> Unit)? = null
    var onTap: ((x: Float, y: Float) -> Unit)? = null

    init {
        setEGLContextClientVersion(2)  // OpenGL ES 2.0 - Mali-G52 compatible
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        renderer = Live2DRenderer(context)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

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
            onTap?.invoke(x, y)
            // Tap on model = idle motion + add love
            queueEvent {
                renderer.onTap(x / width.toFloat(), y / height.toFloat())
            }
        }
        return true
    }

    fun getLove(): Int = renderer.tapCount

    override fun onPause() {
        super.onPause()
        queueEvent { renderer.onPause() }
    }

    override fun onResume() {
        super.onResume()
        queueEvent { renderer.onResume() }
    }
}
