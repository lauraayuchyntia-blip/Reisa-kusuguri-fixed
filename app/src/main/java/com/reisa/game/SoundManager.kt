package com.reisa.game

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.util.Log

/**
 * SoundManager — handles BGM (MediaPlayer looping) + SE/Voice (SoundPool one-shots)
 * All files in assets/sound/
 */
object SoundManager {
    private const val TAG = "SoundManager"

    // ── BGM ──────────────────────────────────────────────────────────────────
    private var bgmPlayer: MediaPlayer? = null
    private var currentBgm: String = ""
    var bgmVolume: Float = 0.5f

    // ── SE & Voice ───────────────────────────────────────────────────────────
    private var soundPool: SoundPool? = null
    private val soundIds = mutableMapOf<String, Int>()   // assetName → soundPool ID
    private val loadedIds = mutableSetOf<Int>()          // IDs that finished loading

    // Sound file mappings
    val SE_DONG        = "se_dong.ogg"
    val SE_POPUP       = "se_popup.ogg"
    val SE_ACHIEVEMENT = "se_achievement.ogg"
    val SE_LICK        = "se_lick.ogg"
    val SE_VIBRATE     = "se_vibrate.ogg"

    // Voice per pitch level (normal / bound)
    val VOICE_LOW      = "voice_low.ogg"
    val VOICE_LOW_B    = "voice_low_bound.ogg"
    val VOICE_MID      = "voice_mid.ogg"
    val VOICE_MID_B    = "voice_mid_bound.ogg"
    val VOICE_HIGH     = "voice_high.ogg"
    val VOICE_HIGH_B   = "voice_high_bound.ogg"

    fun init(ctx: Context) {
        // Build SoundPool
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(attrs)
            .build()

        soundPool?.setOnLoadCompleteListener { _, sampleId, _ ->
            loadedIds.add(sampleId)
        }

        // Pre-load all SE/Voice files
        val toLoad = listOf(
            SE_DONG, SE_POPUP, SE_ACHIEVEMENT, SE_LICK, SE_VIBRATE,
            VOICE_LOW, VOICE_LOW_B, VOICE_MID, VOICE_MID_B, VOICE_HIGH, VOICE_HIGH_B
        )
        for (name in toLoad) {
            try {
                val afd = ctx.assets.openFd("sound/$name")
                val id  = soundPool?.load(afd, 1) ?: -1
                if (id > 0) soundIds[name] = id
                afd.close()
            } catch (e: Exception) {
                Log.w(TAG, "Cannot load SE: $name — ${e.message}")
            }
        }
    }

    // ── BGM ──────────────────────────────────────────────────────────────────
    fun playBgm(ctx: Context, fileName: String = "bgm_loop1.ogg") {
        if (currentBgm == fileName && bgmPlayer?.isPlaying == true) return
        stopBgm()
        try {
            val afd = ctx.assets.openFd("sound/$fileName")
            val mp = MediaPlayer()
            mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            afd.close()
            mp.isLooping = true
            mp.setVolume(bgmVolume, bgmVolume)
            // prepareAsync — does NOT block the main thread (avoid ANR)
            mp.setOnPreparedListener { it.start() }
            mp.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "BGM error what=$what extra=$extra")
                true
            }
            mp.prepareAsync()
            bgmPlayer = mp
            currentBgm = fileName
        } catch (e: Exception) {
            Log.w(TAG, "BGM failed: $fileName — ${e.message}")
        }
    }

    fun stopBgm() {
        try { bgmPlayer?.apply { if (isPlaying) stop(); release() } } catch (_: Exception) {}
        bgmPlayer = null
        currentBgm = ""
    }

    fun pauseBgm()  { try { bgmPlayer?.takeIf { it.isPlaying }?.pause() } catch (_: Exception) {} }
    fun resumeBgm() { try { bgmPlayer?.takeIf { !it.isPlaying }?.start() } catch (_: Exception) {} }

    // ── SE / Voice ────────────────────────────────────────────────────────────
    fun playSe(name: String, vol: Float = 0.8f) {
        val id = soundIds[name] ?: return
        if (id !in loadedIds) return  // not loaded yet
        soundPool?.play(id, vol, vol, 1, 0, 1f)
    }

    // Play voice based on current state
    fun playVoice(sockOn: Boolean) {
        // Pick random pitch: low / mid / high
        val voices = if (sockOn) {
            listOf(VOICE_LOW_B, VOICE_MID_B, VOICE_HIGH_B)
        } else {
            listOf(VOICE_LOW, VOICE_MID, VOICE_HIGH)
        }
        playSe(voices.random())
    }

    fun release() {
        stopBgm()
        soundPool?.release()
        soundPool = null
        soundIds.clear()
        loadedIds.clear()
    }
}
