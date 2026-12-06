package com.reisa.game

import android.content.Context
import android.content.SharedPreferences

/**
 * GameState — persistent game data via SharedPreferences
 * Load with GameState.load(ctx) in onCreate, save automatically on mutations.
 */
object GameState {

    private const val PREFS = "reisa_save"

    // ── Persistent fields ─────────────────────────────────────────────────────
    var lovePoints:  Int     = 0
        private set
    var sockOn:      Boolean = true   // sock mode (口缚 = bound voice/state)
    var blindfoldOn: Boolean = false  // blindfold mode
    var mouseOn:     Boolean = false  // mouse/bite mode
    var chatVisible: Boolean = true
    var autoMode:    Boolean = false
    var achievements: MutableSet<Int> = mutableSetOf()

    private var prefs: SharedPreferences? = null

    // ── Action config ─────────────────────────────────────────────────────────
    /** Cost in love points to unlock each action button (index 0..5) */
    val actionCosts = listOf(0, 100, 200, 300, 400, 500)

    /** Motion groups per action button — multiple = random pick */
    val actionMotions = listOf(
        listOf("idle"),
        listOf("01_shou"),
        listOf("02_yumao"),
        listOf("03_weiba"),
        listOf("04_tian"),
        listOf("05_sz", "06_zdb")
    )

    // ── Chat lines per action index ───────────────────────────────────────────
    val chatLines = mapOf(
        0 to listOf("むふふ…♡", "えへへ♡", "もっとしてほしい…", "きもちぃ…"),
        1 to listOf("やめて…♡", "そこは…だめ♡", "あんっ…♡"),
        2 to listOf("くすぐったい！", "ふわふわする…♡", "もっと…"),
        3 to listOf("しっぽ触らないで！", "んっ…♡", "敏感なの…"),
        4 to listOf("ぺろぺろしてる…♡", "あまい…", "んんっ…♡"),
        5 to listOf("…♡", "うふふ♡", "どこ触るの？")
    )

    // ── Achievement definitions ───────────────────────────────────────────────
    data class Achievement(val id: Int, val name: String, val desc: String, val threshold: Int)

    val allAchievements = listOf(
        Achievement(0, "はじめまして", "初めてタップ", 1),
        Achievement(1, "なかよし",    "愛情100達成",   100),
        Achievement(2, "だいすき",    "愛情300達成",   300),
        Achievement(3, "あいしてる",  "愛情500達成",   500),
        Achievement(4, "もっとして",  "愛情1000達成",  1000)
    )

    // ── Load / Save ───────────────────────────────────────────────────────────
    fun load(ctx: Context) {
        prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        lovePoints   = prefs!!.getInt("love", 0)
        sockOn       = prefs!!.getBoolean("sock", true)
        blindfoldOn  = prefs!!.getBoolean("blindfold", false)
        mouseOn      = prefs!!.getBoolean("mouse", false)
        chatVisible  = prefs!!.getBoolean("chat", true)
        autoMode     = prefs!!.getBoolean("auto", false)
        val achSet   = prefs!!.getStringSet("achievements", emptySet()) ?: emptySet()
        achievements = achSet.mapNotNull { it.toIntOrNull() }.toMutableSet()
    }

    private fun save() {
        prefs?.edit()
            ?.putInt("love", lovePoints)
            ?.putBoolean("sock", sockOn)
            ?.putBoolean("blindfold", blindfoldOn)
            ?.putBoolean("mouse", mouseOn)
            ?.putBoolean("chat", chatVisible)
            ?.putBoolean("auto", autoMode)
            ?.putStringSet("achievements", achievements.map { it.toString() }.toSet())
            ?.apply()
    }

    // ── Mutations (auto-save) ─────────────────────────────────────────────────
    fun addLove(amount: Int): List<Achievement> {
        lovePoints += amount
        val newAch = checkAchievements()
        save()
        return newAch
    }

    fun setLove(amount: Int) {
        lovePoints = amount
        save()
    }

    fun toggleSock(): Boolean {
        sockOn = !sockOn; save(); return sockOn
    }

    fun toggleBlindfold(): Boolean {
        blindfoldOn = !blindfoldOn; save(); return blindfoldOn
    }

    fun toggleMouse(): Boolean {
        mouseOn = !mouseOn; save(); return mouseOn
    }

    fun toggleChat(): Boolean {
        chatVisible = !chatVisible; save(); return chatVisible
    }

    fun toggleAuto(): Boolean {
        autoMode = !autoMode; save(); return autoMode
    }

    fun isActionUnlocked(index: Int): Boolean {
        return lovePoints >= (actionCosts.getOrElse(index) { Int.MAX_VALUE })
    }

    fun getChatLine(actionIndex: Int): String {
        val lines = chatLines[actionIndex] ?: return "♡"
        return lines.random()
    }

    // Returns newly unlocked achievements
    private fun checkAchievements(): List<Achievement> {
        val newlyUnlocked = allAchievements.filter { ach ->
            ach.id !in achievements && lovePoints >= ach.threshold
        }
        newlyUnlocked.forEach { achievements.add(it.id) }
        return newlyUnlocked
    }

    fun isAchievementUnlocked(id: Int) = id in achievements
}
