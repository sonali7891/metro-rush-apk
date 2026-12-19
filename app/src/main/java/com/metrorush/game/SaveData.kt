package com.metrorush.game

import android.content.Context

data class RunnerSkin(
    val id: Int,
    val name: String,
    val price: Int,
    val hoodie: FloatArray,
    val cap: FloatArray,
    val hexSwatch: Int
)

class SaveData(context: Context) {
    private val prefs = context.getSharedPreferences("metro_rush_save", Context.MODE_PRIVATE)

    var bestScore: Int
        get() = prefs.getInt("best_score", 0)
        set(v) = prefs.edit().putInt("best_score", v).apply()

    var coins: Int
        get() = prefs.getInt("coins", 250) // starter coins so player can try shop early!
        set(v) = prefs.edit().putInt("coins", maxOf(0, v)).apply()

    var hoverboards: Int
        get() = prefs.getInt("hoverboards", 3) // start with 3 free hoverboards!
        set(v) = prefs.edit().putInt("hoverboards", maxOf(0, v)).apply()

    var totalRuns: Int
        get() = prefs.getInt("total_runs", 0)
        set(v) = prefs.edit().putInt("total_runs", v).apply()

    var musicEnabled: Boolean
        get() = prefs.getBoolean("music_on", true)
        set(v) = prefs.edit().putBoolean("music_on", v).apply()

    var sfxEnabled: Boolean
        get() = prefs.getBoolean("sfx_on", true)
        set(v) = prefs.edit().putBoolean("sfx_on", v).apply()

    var selectedSkin: Int
        get() = prefs.getInt("selected_skin", 0)
        set(v) = prefs.edit().putInt("selected_skin", v).apply()

    fun isSkinUnlocked(id: Int): Boolean {
        if (id == 0) return true
        return prefs.getBoolean("skin_unlocked_$id", false)
    }

    fun unlockSkin(id: Int) {
        prefs.edit().putBoolean("skin_unlocked_$id", true).apply()
    }

    fun getUpgradeLevel(key: String): Int = prefs.getInt("upg_$key", 1).coerceIn(1, 5)

    fun setUpgradeLevel(key: String, lvl: Int) {
        prefs.edit().putInt("upg_$key", lvl.coerceIn(1, 5)).apply()
    }

    fun upgradeDuration(key: String, baseSec: Float): Float {
        return baseSec + (getUpgradeLevel(key) - 1) * 3.0f
    }

    fun upgradeCost(key: String): Int {
        val lvl = getUpgradeLevel(key)
        return when (lvl) {
            1 -> 200
            2 -> 450
            3 -> 850
            4 -> 1400
            else -> 0
        }
    }

    companion object {
        const val UPG_MAGNET = "magnet"
        const val UPG_JETPACK = "jetpack"
        const val UPG_SNEAKERS = "sneakers"
        const val UPG_MULTIPLIER = "multiplier"
        const val HOVERBOARD_COST = 150

        val SKINS = listOf(
            RunnerSkin(0, "BLAZE", 0, floatArrayOf(0.95f, 0.24f, 0.26f), floatArrayOf(0.08f, 0.72f, 0.90f), 0xFFF23D42.toInt()),
            RunnerSkin(1, "CYBER", 400, floatArrayOf(0.05f, 0.78f, 0.96f), floatArrayOf(1.00f, 0.22f, 0.56f), 0xFF0DC7F5.toInt()),
            RunnerSkin(2, "SOLAR", 800, floatArrayOf(1.00f, 0.68f, 0.08f), floatArrayOf(0.18f, 0.22f, 0.34f), 0xFFFFAD14.toInt()),
            RunnerSkin(3, "VIPER", 1200, floatArrayOf(0.18f, 0.84f, 0.44f), floatArrayOf(0.98f, 0.84f, 0.16f), 0xFF2ED670.toInt())
        )
    }
}
