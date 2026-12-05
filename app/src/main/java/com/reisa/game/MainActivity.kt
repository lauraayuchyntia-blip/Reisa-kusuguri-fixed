package com.reisa.game

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.reisa.game.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val handler = Handler(Looper.getMainLooper())
    private var autoRunnable: Runnable? = null

    // Action button configs: (motionGroup, loveRequired, label)
    private val actions = listOf(
        Triple("idle",     0,   "Daiji"),
        Triple("01_shou",  100, "Shou"),
        Triple("02_yumao", 200, "Yumao"),
        Triple("03_weiba", 300, "Weiba"),
        Triple("04_tian",  400, "Tian"),
        Triple("05_sz",    500, "Sz")
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Hide system UI for fullscreen
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        )

        setupActionButtons()
        setupRightButtons()
        updateUI()

        // Tap on Live2D = add love
        binding.live2dView.onTap = { _, _ ->
            GameState.addLove(10)
            handler.post { updateUI() }
        }
    }

    private fun setupActionButtons() {
        val container = binding.actionButtons
        container.removeAllViews()

        for ((index, action) in actions.withIndex()) {
            val (group, cost, _) = action
            val unlocked = GameState.isActionUnlocked(index)

            val btn = layoutInflater.inflate(
                R.layout.action_button_item, container, false
            )
            val ibtn = btn.findViewById<ImageButton>(R.id.action_btn)
            val costLabel = btn.findViewById<TextView>(R.id.cost_label)
            val lockIcon = btn.findViewById<View>(R.id.lock_icon)

            if (cost > 0) {
                costLabel.text = "♥$cost"
                costLabel.visibility = View.VISIBLE
            }
            lockIcon.visibility = if (unlocked) View.GONE else View.VISIBLE
            ibtn.alpha = if (unlocked) 1f else 0.5f

            ibtn.setOnClickListener {
                if (GameState.isActionUnlocked(index)) {
                    binding.live2dView.playMotion(group, 0)
                }
            }
            container.addView(btn)
        }
    }

    private fun setupRightButtons() {
        // Chat toggle
        binding.btnChat.setOnClickListener {
            GameState.chatVisible = !GameState.chatVisible
            binding.lblChatState.text = if (GameState.chatVisible) "ON" else "OFF"
            binding.lblChatState.setTextColor(
                if (GameState.chatVisible) 0xFFFFFFFF.toInt() else 0xFF888888.toInt()
            )
        }

        // Sock toggle
        binding.btnSock.setOnClickListener {
            GameState.sockVisible = !GameState.sockVisible
            binding.lblSockState.text = if (GameState.sockVisible) "ON" else "OFF"
            binding.lblSockState.setTextColor(
                if (GameState.sockVisible) 0xFFFFFFFF.toInt() else 0xFF888888.toInt()
            )
        }

        // Auto mode
        binding.btnAuto.setOnClickListener {
            GameState.autoMode = !GameState.autoMode
            binding.live2dView.setAutoMode(GameState.autoMode)
            binding.lblAutoState.text = if (GameState.autoMode) "ON" else "OFF"
            binding.lblAutoState.setTextColor(
                if (GameState.autoMode) 0xFFFFFFFF.toInt() else 0xFF888888.toInt()
            )

            if (GameState.autoMode) startAutoMode() else stopAutoMode()
        }

        // Eye toggle (hide/show character)
        binding.btnEye.setOnClickListener {
            binding.live2dView.visibility =
                if (binding.live2dView.visibility == View.VISIBLE) View.INVISIBLE
                else View.VISIBLE
        }
    }

    private fun startAutoMode() {
        val motionGroups = listOf("01_shou", "02_yumao", "03_weiba", "04_tian")
        var idx = 0
        autoRunnable = object : Runnable {
            override fun run() {
                if (GameState.autoMode) {
                    val group = motionGroups[idx % motionGroups.size]
                    binding.live2dView.playMotion(group, 0)
                    idx++
                    handler.postDelayed(this, 4000)
                }
            }
        }
        handler.postDelayed(autoRunnable!!, 1000)
    }

    private fun stopAutoMode() {
        autoRunnable?.let { handler.removeCallbacks(it) }
        autoRunnable = null
    }

    private fun updateUI() {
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
