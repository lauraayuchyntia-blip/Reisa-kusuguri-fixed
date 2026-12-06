package com.reisa.game

/**
 * HitZone — body-part tap detection for Reisa Live2D model
 *
 * Live2D canvas: 1600 × 1222 px, scale 1.31
 * Character is roughly center-aligned, standing/sitting.
 *
 * Normalized coords are based on typical anime character proportions
 * fitted to the original Godot scene zone positions (foot_l, foot_r,
 * leg_l, leg_r, arm_l, arm_r, face from Reisa.scn).
 *
 * X: 0.0 = left edge, 1.0 = right edge
 * Y: 0.0 = top edge,  1.0 = bottom edge
 */
data class HitZone(
    val name: String,
    val xMin: Float,
    val xMax: Float,
    val yMin: Float,
    val yMax: Float,
    /** motion group to play */
    val motionGroup: String,
    /** which SE to play */
    val seKey: String,
    /** chat lines for this zone */
    val chatLines: List<String>,
    /** love points gained per tap */
    val loveGain: Int = 3
)

object HitZones {

    /**
     * All 7 hit zones mapped to approximate screen regions.
     * Coordinates tuned for a full-body character occupying ~70% of
     * screen height, centered horizontally.
     *
     * Zone layout (top → bottom):
     *   face     : upper 20% of screen, center 40%
     *   arm_l    : 20-55% Y, left 15-35% X
     *   arm_r    : 20-55% Y, right 65-85% X
     *   leg_l    : 55-75% Y, left 25-45% X
     *   leg_r    : 55-75% Y, right 55-75% X
     *   foot_l   : 75-95% Y, left 20-42% X
     *   foot_r   : 75-95% Y, right 58-80% X
     */
    val zones = listOf(
        HitZone(
            name        = "face",
            xMin        = 0.30f, xMax = 0.70f,
            yMin        = 0.05f, yMax = 0.28f,
            motionGroup = "idle",
            seKey       = SoundManager.SE_DONG,
            chatLines   = listOf("やめて…♡", "こっち見ないで…", "えっ…♡", "む…♡"),
            loveGain    = 4
        ),
        HitZone(
            name        = "arm_l",
            xMin        = 0.08f, xMax = 0.35f,
            yMin        = 0.20f, yMax = 0.58f,
            motionGroup = "01_shou",
            seKey       = SoundManager.SE_DONG,
            chatLines   = listOf("やめて…♡", "そこは…だめ♡", "あんっ…♡", "てっ…♡"),
            loveGain    = 5
        ),
        HitZone(
            name        = "arm_r",
            xMin        = 0.65f, xMax = 0.92f,
            yMin        = 0.20f, yMax = 0.58f,
            motionGroup = "01_shou",
            seKey       = SoundManager.SE_DONG,
            chatLines   = listOf("やめて…♡", "そこは…だめ♡", "あんっ…♡", "てっ…♡"),
            loveGain    = 5
        ),
        HitZone(
            name        = "leg_l",
            xMin        = 0.18f, xMax = 0.46f,
            yMin        = 0.55f, yMax = 0.78f,
            motionGroup = "03_weiba",
            seKey       = SoundManager.SE_VIBRATE,
            chatLines   = listOf("しっぽ触らないで！", "んっ…♡", "敏感なの…", "そこ…♡"),
            loveGain    = 5
        ),
        HitZone(
            name        = "leg_r",
            xMin        = 0.54f, xMax = 0.82f,
            yMin        = 0.55f, yMax = 0.78f,
            motionGroup = "03_weiba",
            seKey       = SoundManager.SE_VIBRATE,
            chatLines   = listOf("しっぽ触らないで！", "んっ…♡", "敏感なの…", "そこ…♡"),
            loveGain    = 5
        ),
        HitZone(
            name        = "foot_l",
            xMin        = 0.12f, xMax = 0.44f,
            yMin        = 0.75f, yMax = 0.97f,
            motionGroup = "02_yumao",
            seKey       = SoundManager.SE_LICK,
            chatLines   = listOf("くすぐったい！", "ふわふわする…♡", "もっと…", "あしっ…"),
            loveGain    = 6
        ),
        HitZone(
            name        = "foot_r",
            xMin        = 0.56f, xMax = 0.88f,
            yMin        = 0.75f, yMax = 0.97f,
            motionGroup = "02_yumao",
            seKey       = SoundManager.SE_LICK,
            chatLines   = listOf("くすぐったい！", "ふわふわする…♡", "もっと…", "あしっ…"),
            loveGain    = 6
        )
    )

    /**
     * Detect which hit zone was tapped.
     * @param nx normalized X (0..1, left→right)
     * @param ny normalized Y (0..1, top→bottom)
     * @return matched HitZone or null (body center → generic tap)
     */
    fun detect(nx: Float, ny: Float): HitZone? {
        return zones.firstOrNull { z ->
            nx in z.xMin..z.xMax && ny in z.yMin..z.yMax
        }
    }
}
