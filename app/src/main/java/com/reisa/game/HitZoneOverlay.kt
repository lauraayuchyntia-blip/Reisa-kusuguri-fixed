package com.reisa.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/**
 * Debug overlay — draws hit zones as semi-transparent rectangles.
 * Set visibility = VISIBLE in MainActivity for debug builds.
 * Keep GONE in production.
 */
class HitZoneOverlay @JvmOverloads constructor(
    ctx: Context,
    attrs: AttributeSet? = null
) : View(ctx, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 28f
        isFakeBoldText = true
        setShadowLayer(2f, 1f, 1f, Color.BLACK)
    }

    private val colors = listOf(
        0xFF_FF4444L, 0xFF_44FF44L, 0xFF_4488FFL,
        0xFF_FFAA00L, 0xFF_FF44FFL, 0xFF_00FFFFL, 0xFF_FFFF00L
    )

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        HitZones.zones.forEachIndexed { i, zone ->
            val col = (colors[i % colors.size] and 0xFFFFFFFFL).toInt()
            val rect = RectF(zone.xMin * w, zone.yMin * h, zone.xMax * w, zone.yMax * h)
            fillPaint.color = col and 0x00FFFFFF or 0x33000000
            paint.color = col
            canvas.drawRoundRect(rect, 8f, 8f, fillPaint)
            canvas.drawRoundRect(rect, 8f, 8f, paint)
            canvas.drawText(zone.name, rect.left + 6f, rect.top + 32f, textPaint)
        }
    }
}
