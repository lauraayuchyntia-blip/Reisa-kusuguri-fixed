package com.reisa.game

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.animation.AnimationUtils
import android.view.animation.Animation
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.reisa.game.databinding.ActivityMainBinding
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val handler  = Handler(Looper.getMainLooper())
    private var autoRunnable: Runnable? = null
    private lateinit var titleFont: Typeface

    // Action button configs: (motionGroup, uiAssetName, loveAdd per click)
    private data class ActionDef(val group: String, val icon: String, val loveGain: Int = 5)

    private val actions = listOf(
        ActionDef("idle",     "ic_triangle",    2),
        ActionDef("01_shou", "btn_shou",        5),
        ActionDef("02_yumao","btn_yumao_weiba", 5),
        ActionDef("03_weiba","btn_yumao_weiba", 5),
        ActionDef("04_tian", "btn_tian",        8),
        ActionDef("05_sz",   "btn_sz",         10)
    )

    // ── Storage permission ────────────────────────────────────────────────────
    private fun requestStoragePermission() {
        // Android 10+ (API 29+): getExternalFilesDir() TIDAK butuh permission
        // Android 9 ke bawah: butuh WRITE_EXTERNAL_STORAGE
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
                    100
                )
            }
        }
        // Android 10+: auto granted untuk folder app sendiri, ga perlu minta
    }

    // ── Logger — tulis logcat setiap app keluar (crash maupun normal) ─────────
    private fun writeLogcat(reason: String, throwable: Throwable? = null) {
        try {
            val dir = getExternalFilesDir(null) ?: return
            // Hapus log lama biar ga numpuk
            dir.listFiles { f -> f.name.endsWith(".logcat") }?.forEach { it.delete() }

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val logFile = File(dir, "log_$timestamp.logcat")

            val logcatOut = try {
                Runtime.getRuntime().exec("logcat -d -t 500 *:V").inputStream
                    .bufferedReader().readText()
            } catch (e: Exception) { "logcat failed: ${e.message}" }

            logFile.writeText(buildString {
                appendLine("=== REISA LOG ===")
                appendLine("Time: $timestamp")
                appendLine("Reason: $reason")
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} Android ${Build.VERSION.RELEASE}")
                appendLine()
                if (throwable != null) {
                    appendLine("=== EXCEPTION ===")
                    val sw = StringWriter(); throwable.printStackTrace(PrintWriter(sw))
                    appendLine(sw.toString())
                    appendLine()
                }
                appendLine("=== LOGCAT ===")
                appendLine(logcatOut)
            })
            Log.i("Logger", "Log saved: ${logFile.absolutePath}")
        } catch (e: Exception) {
            Log.e("Logger", "Failed to write log: ${e.message}")
        }
    }

    private var logTimer: java.util.Timer? = null

    private fun setupCrashLogger() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            writeLogcat("CRASH — thread: ${thread.name}", throwable)
            defaultHandler?.uncaughtException(thread, throwable)
        }
        // Tulis logcat tiap 3 detik — kalau app crash, log terakhir tetap ada
        logTimer = java.util.Timer().also {
            it.scheduleAtFixedRate(object : java.util.TimerTask() {
                override fun run() { writeLogcat("auto — app running") }
            }, 3000L, 3000L)
        }
    }

    private fun stopLogTimer() {
        logTimer?.cancel()
        logTimer = null
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────────
    override fun onCreate(savedInstanceState: Bundle?) {
        // Pasang crash logger PERTAMA sebelum apapun
        setupCrashLogger()

        // Minta permission storage (Android <= 9 butuh runtime request)
        requestStoragePermission()

        // Buat folder + tulis marker — kalau crash setelah ini, file tetap ada
        try {
            val dir = getExternalFilesDir(null)
            dir?.mkdirs()
            File(dir, "app_started.txt").writeText(
                "Started: ${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}\n" +
                "Device: ${Build.MANUFACTURER} ${Build.MODEL} Android ${Build.VERSION.RELEASE}\n"
            )
        } catch (_: Exception) {}

        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Load save data
        GameState.load(this)

        // Init sound
        SoundManager.init(this)

        // Load custom font
        titleFont = try {
            Typeface.createFromAsset(assets, "title.ttf")
        } catch (e: Exception) { Typeface.DEFAULT }

        // Fullscreen immersive — compatible Android 5–14+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.let { ctrl ->
                ctrl.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                ctrl.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            )
        }

        binding.tvLove.typeface = titleFont

        // Heart icon from asset
        setAssetIcon(binding.ivHeart, "ic_heart")

        setupActionButtons()
        setupRightButtons()
        updateLoveUI()

        // Tap on Live2D → hit zone detection → motion + SE + voice + chat + love
        binding.live2dView.onTap = { x, y ->
            val viewW = binding.live2dView.width.toFloat()
            val viewH = binding.live2dView.height.toFloat()
            if (viewW > 0 && viewH > 0) {
                val nx = x / viewW
                val ny = y / viewH
                val zone = HitZones.detect(nx, ny)
                if (zone != null) {
                    // Specific zone tapped — play zone motion
                    val varCount = when (zone.motionGroup) {
                        "01_shou"  -> 4
                        "02_yumao" -> 2
                        "03_weiba" -> 2
                        "04_tian"  -> 4
                        "05_sz"    -> 4
                        "06_zdb"   -> 5
                        else       -> 1
                    }
                    binding.live2dView.playMotion(zone.motionGroup, (0 until varCount).random())
                    SoundManager.playSe(zone.seKey)
                    SoundManager.playVoice(GameState.sockOn)
                    if (GameState.chatVisible) showChat(zone.chatLines.random())
                    val newAch = GameState.addLove(zone.loveGain)
                    handler.post {
                        updateLoveUI()
                        showAchievements(newAch)
                    }
                } else {
                    // Generic tap on body center → idle react + voice
                    binding.live2dView.playMotion("idle", 0)
                    SoundManager.playVoice(GameState.sockOn)
                    if (GameState.chatVisible) showChat(
                        listOf("むふふ…♡", "えへへ♡", "もっとしてほしい…", "きもちぃ…").random()
                    )
                    val newAch = GameState.addLove(2)
                    handler.post {
                        updateLoveUI()
                        showAchievements(newAch)
                    }
                }
            }
        }

        // Start BGM
        SoundManager.playBgm(this, "bgm_loop1.ogg")

        // If auto was saved on, resume it
        if (GameState.autoMode) startAutoMode()
    }

    override fun onResume() {
        super.onResume()
        binding.live2dView.onResume()
        SoundManager.resumeBgm()
    }

    override fun onPause() {
        super.onPause()
        binding.live2dView.onPause()
        SoundManager.pauseBgm()
        stopAutoMode()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopLogTimer()
        SoundManager.release()
        writeLogcat(if (isFinishing) "user closed app" else "system destroyed activity")
    }

    // ── Action buttons (left panel) ───────────────────────────────────────────
    private fun setupActionButtons() {
        val container = binding.actionButtons
        container.removeAllViews()

        for ((index, action) in actions.withIndex()) {
            val unlocked = GameState.isActionUnlocked(index)
            val cost     = GameState.actionCosts.getOrElse(index) { 0 }

            val btn      = layoutInflater.inflate(R.layout.action_button_item, container, false)
            val iconView = btn.findViewById<ImageView>(R.id.action_icon)
            val costLbl  = btn.findViewById<TextView>(R.id.cost_label)
            val lockIco  = btn.findViewById<ImageView>(R.id.lock_icon)

            setAssetIcon(iconView, action.icon)

            // Cost label
            if (cost > 0 && !unlocked) {
                costLbl.text = "♥$cost"
                costLbl.typeface = titleFont
                costLbl.visibility = View.VISIBLE
            } else {
                costLbl.visibility = View.GONE
            }

            // Lock state
            if (unlocked) {
                lockIco.visibility = View.GONE
                iconView.alpha = 1f
            } else {
                setAssetIcon(lockIco, "ic_lock_small")
                lockIco.visibility = View.VISIBLE
                iconView.alpha = 0.4f
            }

            btn.setOnClickListener {
                if (!GameState.isActionUnlocked(index)) {
                    // Show cost hint
                    SoundManager.playSe(SoundManager.SE_DONG)
                    Toast.makeText(this, "♥${cost}必要", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }

                // Play motion with random variation
                val motions  = GameState.actionMotions.getOrElse(index) { listOf("idle") }
                val varCount = when (action.group) {
                    "01_shou" -> 4; "02_yumao" -> 2; "03_weiba" -> 2
                    "04_tian" -> 4; "05_sz"    -> 4; "06_zdb"   -> 5; else -> 1
                }
                binding.live2dView.playMotion(action.group, (0 until varCount).random())

                // SE
                when (action.group) {
                    "04_tian" -> SoundManager.playSe(SoundManager.SE_LICK)
                    "05_sz"   -> SoundManager.playSe(SoundManager.SE_VIBRATE)
                    else      -> SoundManager.playSe(SoundManager.SE_DONG)
                }

                // Voice
                SoundManager.playVoice(GameState.sockOn)

                // Chat bubble
                if (GameState.chatVisible) showChat(GameState.getChatLine(index))

                // Love + achievements
                val newAch = GameState.addLove(action.loveGain)
                handler.post {
                    updateLoveUI()
                    showAchievements(newAch)
                }
            }

            container.addView(btn)
        }
    }

    // ── Right buttons ─────────────────────────────────────────────────────────
    private fun setupRightButtons() {
        setAssetIcon(binding.btnChat,        "btn_chat")
        setAssetIcon(binding.btnSock,        "btn_sock")
        setAssetIcon(binding.btnBlindfold,   "btn_blindfold")
        setAssetIcon(binding.btnMouse,       "btn_mouse")
        setAssetIcon(binding.btnVibrate,     "btn_vibrate")
        setAssetIcon(binding.btnAuto,        "btn_auto")
        setAssetIcon(binding.btnEye,         "btn_eye")
        setAssetIcon(binding.btnReset,       "btn_reset")
        setAssetIcon(binding.btnAchievement, "btn_achievement")

        binding.lblChatState.typeface     = titleFont
        binding.lblSockState.typeface     = titleFont
        binding.lblAutoState.typeface     = titleFont
        binding.lblBlindfoldState.typeface = titleFont
        binding.lblMouseState.typeface    = titleFont

        // Initial labels
        updateToggleLabel(binding.lblChatState,     GameState.chatVisible)
        updateToggleLabel(binding.lblSockState,     GameState.sockOn)
        updateToggleLabel(binding.lblBlindfoldState, GameState.blindfoldOn)
        updateToggleLabel(binding.lblMouseState,    GameState.mouseOn)
        updateToggleLabel(binding.lblAutoState,     GameState.autoMode)

        // Achievement popup
        binding.btnAchievement.setOnClickListener {
            SoundManager.playSe(SoundManager.SE_POPUP)
            AchievementDialog(this, titleFont).show()
        }

        // Chat toggle — show/hide chat bubble
        binding.btnChat.setOnClickListener {
            SoundManager.playSe(SoundManager.SE_DONG)
            updateToggleLabel(binding.lblChatState, GameState.toggleChat())
        }

        // Sock toggle — normal ↔ 口缚 (gag / bound) voice mode
        binding.btnSock.setOnClickListener {
            SoundManager.playSe(SoundManager.SE_DONG)
            updateToggleLabel(binding.lblSockState, GameState.toggleSock())
        }

        // Blindfold toggle — changes eye state
        binding.btnBlindfold.setOnClickListener {
            SoundManager.playSe(SoundManager.SE_DONG)
            val on = GameState.toggleBlindfold()
            updateToggleLabel(binding.lblBlindfoldState, on)
            // Play blindfold-on motion when toggled on
            if (on) binding.live2dView.playMotion("idle", 0)
        }

        // Mouse toggle — bite/restrain mode
        binding.btnMouse.setOnClickListener {
            SoundManager.playSe(SoundManager.SE_DONG)
            val on = GameState.toggleMouse()
            updateToggleLabel(binding.lblMouseState, on)
        }

        // Vibrate — instant SE + motion
        binding.btnVibrate.setOnClickListener {
            SoundManager.playSe(SoundManager.SE_VIBRATE)
            SoundManager.playVoice(GameState.sockOn)
            binding.live2dView.playMotion("05_sz", (0 until 4).random())
            if (GameState.chatVisible) showChat(listOf("やっ…♡", "そこ…だめ♡", "ふるえる…♡").random())
            val newAch = GameState.addLove(3)
            handler.post { updateLoveUI(); showAchievements(newAch) }
        }

        // Auto mode
        binding.btnAuto.setOnClickListener {
            SoundManager.playSe(SoundManager.SE_DONG)
            val on = GameState.toggleAuto()
            updateToggleLabel(binding.lblAutoState, on)
            if (on) startAutoMode() else stopAutoMode()
        }

        // Eye — hide/show Live2D model
        binding.btnEye.setOnClickListener {
            binding.live2dView.visibility =
                if (binding.live2dView.visibility == View.VISIBLE) View.INVISIBLE
                else View.VISIBLE
        }

        // Reset — back to idle motion (long press = toggle debug hit zones)
        binding.btnReset.setOnClickListener {
            SoundManager.playSe(SoundManager.SE_DONG)
            binding.live2dView.playMotion("idle", 0)
        }
        binding.btnReset.setOnLongClickListener {
            val overlay = binding.hitZoneOverlay
            overlay.visibility = if (overlay.visibility == View.GONE) View.VISIBLE else View.GONE
            true
        }
    }

    // ── Auto mode ─────────────────────────────────────────────────────────────
    private fun startAutoMode() {
        val groups = listOf("01_shou","02_yumao","03_weiba","04_tian","05_sz")
        var idx = 0
        autoRunnable = object : Runnable {
            override fun run() {
                if (!GameState.autoMode) return
                val g = groups[idx % groups.size]
                val varCount = when(g) {
                    "01_shou" -> 4; "02_yumao" -> 2; "03_weiba" -> 2
                    "04_tian" -> 4; "05_sz"    -> 4; "06_zdb"   -> 5; else -> 1
                }
                binding.live2dView.playMotion(g, (0 until varCount).random())
                SoundManager.playVoice(GameState.sockOn)
                if (GameState.chatVisible) showChat(GameState.getChatLine(idx % 6))
                idx++
                handler.postDelayed(this, 5_000L)
            }
        }
        handler.postDelayed(autoRunnable!!, 2_000L)
    }

    private fun stopAutoMode() {
        autoRunnable?.let { handler.removeCallbacks(it) }
        autoRunnable = null
    }

    // ── Chat bubble ───────────────────────────────────────────────────────────
    private fun showChat(text: String) {
        val chatView = binding.tvChat
        handler.removeCallbacksAndMessages("chat")

        chatView.text = text
        if (chatView.visibility != View.VISIBLE) {
            chatView.visibility = View.VISIBLE
            chatView.startAnimation(AnimationUtils.loadAnimation(this, R.anim.fade_in))
        }

        handler.postDelayed({
            val fadeOut = AnimationUtils.loadAnimation(this, R.anim.fade_out)
            fadeOut.setAnimationListener(object : Animation.AnimationListener {
                override fun onAnimationStart(a: Animation) {}
                override fun onAnimationRepeat(a: Animation) {}
                override fun onAnimationEnd(a: Animation) {
                    chatView.visibility = View.GONE
                }
            })
            chatView.startAnimation(fadeOut)
        }, 3_000L)
    }

    // ── Achievement popup ─────────────────────────────────────────────────────
    private fun showAchievements(list: List<GameState.Achievement>) {
        if (list.isEmpty()) return
        SoundManager.playSe(SoundManager.SE_ACHIEVEMENT)
        list.forEach { ach ->
            Toast.makeText(this, "🏆 ${ach.name} — ${ach.desc}", Toast.LENGTH_LONG).show()
        }
    }

    // ── UI helpers ────────────────────────────────────────────────────────────
    private fun updateToggleLabel(label: TextView, on: Boolean) {
        label.text = if (on) "ON" else "OFF"
        label.setTextColor(if (on) 0xFFFFFFFF.toInt() else 0xFF666666.toInt())
    }

    private fun updateLoveUI() {
        binding.tvLove.text = GameState.lovePoints.toString()
        setupActionButtons()   // refresh lock/unlock state
    }

    /** Load PNG from assets/ui/<name>.png into an ImageView */
    private fun setAssetIcon(view: ImageView, name: String) {
        try {
            val bmp = assets.open("ui/$name.png").use { BitmapFactory.decodeStream(it) }
            view.setImageBitmap(bmp)
        } catch (_: Exception) { /* keep existing drawable */ }
    }
}
