package com.reisa.game

import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.reisa.game.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val handler = Handler(Looper.getMainLooper())
    private var autoRunnable: Runnable? = null
    private lateinit var titleFont: Typeface

    // Action button configs: (motionGroup, loveRequired, uiAssetName)
    // uiAssetName = filename in assets/ui/ folder (without .png)
    private val actions = listOf(
        Triple("idle",     0,   "ic_triangle"),      // Daiji - idle/gentle
        Triple("01_shou",  100, "btn_shou"),          // Shou - hand
        Triple("02_yumao", 200, "btn_yumao_weiba"),   // Yumao - feather
        Triple("03_weiba", 300, "btn_yumao_weiba"),   // Weiba - tail (same icon, shared)
        Triple("04_tian",  400, "btn_tian"),          // Tian - tongue
        Triple("05_sz",    500, "btn_sz")             // Sz - brush
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Load custom font
        titleFont = try {
            Typeface.createFromAsset(assets, "title.ttf")
        } catch (e: Exception) {
            Typeface.DEFAULT
        }

        // Fullscreen immersive
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        )

        // Apply font to love counter
        binding.tvLove.typeface = titleFont

        // Set heart icon from real game asset
        try {
            val heartBmp = assets.open("ui/ic_heart.png").use { BitmapFactory.decodeStream(it) }
            binding.ivHeart.setImageBitmap(heartBmp)
        } catch (e: Exception) { /* fallback to vector drawable */ }

        setupActionButtons()
        setupRightButtons()
        updateLoveUI()

        // Tap on Live2D = add love
        binding.live2dView.onTap = { _, _ ->
            GameState.addLove(10)
            handler.post { updateLoveUI() }
        }
    }

    /** Load a PNG from assets/ui/ as a Bitmap and set it on an ImageView */
    private fun setAssetIcon(view: ImageView, assetName: String) {
        try {
            val bmp = assets.open("ui/$assetName.png").use {
                BitmapFactory.decodeStream(it)
            }
            view.setImageBitmap(bmp)
        } catch (e: Exception) {
            // fallback: leave as-is
        }
    }

    private fun setupActionButtons() {
        val container = binding.actionButtons
        container.removeAllViews()

        for ((index, action) in actions.withIndex()) {
            val (group, cost, iconName) = action
            val unlocked = GameState.isActionUnlocked(index)

            val btn = layoutInflater.inflate(R.layout.action_button_item, container, false)
            val iconView = btn.findViewById<ImageView>(R.id.action_icon)
            val costLabel = btn.findViewById<TextView>(R.id.cost_label)
            val lockIcon = btn.findViewById<ImageView>(R.id.lock_icon)

            // Set real icon from assets
            setAssetIcon(iconView, iconName)

            // Cost label
            if (cost > 0) {
                costLabel.text = "♥$cost"
                costLabel.typeface = titleFont
                costLabel.visibility = View.VISIBLE
            } else {
                costLabel.visibility = View.GONE
            }

            // Lock icon from assets
            if (unlocked) {
                lockIcon.visibility = View.GONE
                iconView.alpha = 1f
            } else {
                setAssetIcon(lockIcon, "ic_lock_small")
                lockIcon.visibility = View.VISIBLE
                iconView.alpha = 0.45f
            }

            btn.setOnClickListener {
                if (GameState.isActionUnlocked(index)) {
                    // Pick random variation for the group
                    val varCount = GameState.actionMotions[index].size
                    val varIdx = if (varCount > 1) (0 until varCount).random() else 0
                    binding.live2dView.playMotion(group, varIdx)
                    // Add love on action
                    GameState.addLove(5)
                    handler.post { updateLoveUI() }
                }
            }
            container.addView(btn)
        }
    }

    private fun setupRightButtons() {
        // Load icons from assets for right buttons
        binding.btnChat.let { setAssetIcon(it, "btn_chat") }
        binding.btnSock.let { setAssetIcon(it, "btn_sock") }
        binding.btnAuto.let { setAssetIcon(it, "btn_auto") }
        binding.btnEye.let  { setAssetIcon(it, "btn_eye") }
        binding.btnReset.let { setAssetIcon(it, "btn_reset") }

        // Apply font to state labels
        binding.lblChatState.typeface = titleFont
        binding.lblSockState.typeface = titleFont
        binding.lblAutoState.typeface = titleFont

        // Chat toggle
        binding.btnChat.setOnClickListener {
            GameState.chatVisible = !GameState.chatVisible
            updateToggleLabel(binding.lblChatState, GameState.chatVisible)
        }

        // Sock toggle
        binding.btnSock.setOnClickListener {
            GameState.sockVisible = !GameState.sockVisible
            updateToggleLabel(binding.lblSockState, GameState.sockVisible)
        }

        // Auto mode
        binding.btnAuto.setOnClickListener {
            GameState.autoMode = !GameState.autoMode
            updateToggleLabel(binding.lblAutoState, GameState.autoMode)
            if (GameState.autoMode) startAutoMode() else stopAutoMode()
        }

        // Eye - hide/show character
        binding.btnEye.setOnClickListener {
            binding.live2dView.visibility =
                if (binding.live2dView.visibility == View.VISIBLE) View.INVISIBLE
                else View.VISIBLE
        }

        // Reset / camera reset
        binding.btnReset.setOnClickListener {
            binding.live2dView.playMotion("idle", 0)
        }
    }

    private fun updateToggleLabel(label: TextView, on: Boolean) {
        label.text = if (on) "ON" else "OFF"
        label.setTextColor(
            if (on) 0xFFFFFFFF.toInt() else 0xFF666666.toInt()
        )
    }

    private fun startAutoMode() {
        val motionGroups = listOf("01_shou", "02_yumao", "03_weiba", "04_tian", "05_sz")
        var idx = 0
        autoRunnable = object : Runnable {
            override fun run() {
                if (GameState.autoMode) {
                    val group = motionGroups[idx % motionGroups.size]
                    val varCount = when (group) {
                        "01_shou" -> 4
                        "02_yumao" -> 2
                        "03_weiba" -> 2
                        "04_tian" -> 4
                        "05_sz" -> 4
                        else -> 1
                    }
                    val varIdx = (0 until varCount).random()
                    binding.live2dView.playMotion(group, varIdx)
                    idx++
                    handler.postDelayed(this, 5000)
                }
            }
        }
        handler.postDelayed(autoRunnable!!, 1000)
    }

    private fun stopAutoMode() {
        autoRunnable?.let { handler.removeCallbacks(it) }
        autoRunnable = null
    }

    private fun updateLoveUI() {
        binding.tvLove.text = GameState.lovePoints.toString()
        setupActionButtons() // refresh lock state
    }

    override fun onResume() {
        super.onResume()
        binding.live2dView.onResume()
    }

    override fun onPause() {
        super.onPause()
        binding.live2dView.onPause()
        stopAutoMode()
    }
}
