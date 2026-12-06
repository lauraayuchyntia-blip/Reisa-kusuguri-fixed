package com.reisa.game

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*

/**
 * AchievementDialog — full-screen overlay listing all achievements
 * with locked/unlocked state.
 */
class AchievementDialog(ctx: Context, private val titleFont: Typeface?) : Dialog(ctx, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Semi-transparent dim background
        window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            attributes = attributes.apply { dimAmount = 0.75f }
        }

        // Root scroll
        val scroll = ScrollView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 80, 48, 80)
        }

        // Title
        val title = TextView(context).apply {
            text = "🏆 実績"
            textSize = 22f
            setTextColor(Color.parseColor("#FFE0A0"))
            gravity = Gravity.CENTER
            typeface = titleFont ?: Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, 32)
        }
        container.addView(title)

        // Achievement rows
        GameState.allAchievements.forEach { ach ->
            val unlocked = GameState.isAchievementUnlocked(ach.id)
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(24, 16, 24, 16)
                setBackgroundColor(
                    if (unlocked) Color.parseColor("#33FFCC88")
                    else Color.parseColor("#22FFFFFF")
                )
                val params = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                params.setMargins(0, 0, 0, 12)
                layoutParams = params
            }

            // Icon
            val icon = TextView(context).apply {
                text = if (unlocked) "🏆" else "🔒"
                textSize = 24f
                setPadding(0, 0, 24, 0)
            }

            // Text block
            val textBlock = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val nameView = TextView(context).apply {
                text = ach.name
                textSize = 16f
                typeface = titleFont ?: Typeface.DEFAULT_BOLD
                setTextColor(
                    if (unlocked) Color.parseColor("#FFE0A0")
                    else Color.parseColor("#888888")
                )
            }
            val descView = TextView(context).apply {
                text = ach.desc
                textSize = 12f
                setTextColor(
                    if (unlocked) Color.parseColor("#CCCCCC")
                    else Color.parseColor("#555555")
                )
            }

            textBlock.addView(nameView)
            textBlock.addView(descView)
            row.addView(icon)
            row.addView(textBlock)
            container.addView(row)
        }

        // Love points progress
        val progress = TextView(context).apply {
            text = "現在の愛情: ♥${GameState.lovePoints}"
            textSize = 14f
            setTextColor(Color.parseColor("#FF8899"))
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 8)
        }
        container.addView(progress)

        // Close button
        val closeBtn = Button(context).apply {
            text = "閉じる"
            textSize = 16f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#55DD88BB"))
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.setMargins(0, 24, 0, 0)
            layoutParams = params
            setOnClickListener { dismiss() }
        }
        container.addView(closeBtn)

        scroll.addView(container)
        setContentView(scroll)
    }
}
