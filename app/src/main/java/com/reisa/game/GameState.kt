package com.reisa.game

object GameState {
    // Love points (hearts)
    var lovePoints: Int = 0

    // Toggle states
    var chatVisible: Boolean = true
    var sockVisible: Boolean = true
    var autoMode: Boolean = false

    // Action unlock thresholds (love points needed)
    val actionCosts = mapOf(
        0 to 0,    // action 1: free (wave/idle)
        1 to 100,  // action 2: 100 love
        2 to 200,
        3 to 300,
        4 to 400,
        5 to 500
    )

    // Motion groups mapped to action buttons
    val actionMotions = listOf(
        listOf("idle"),                // button 0 - idle wave
        listOf("01_shou"),            // button 1 - 手 (hand)
        listOf("02_yumao"),           // button 2 - 羽毛 (feather)
        listOf("03_weiba"),           // button 3 - 尾巴 (tail)
        listOf("04_tian"),            // button 4 - 舔 (lick)
        listOf("05_sz", "06_zdb")     // button 5 - special
    )

    fun isActionUnlocked(actionIndex: Int): Boolean {
        val cost = actionCosts[actionIndex] ?: return false
        return lovePoints >= cost
    }

    fun addLove(amount: Int) {
        lovePoints += amount
    }
}
