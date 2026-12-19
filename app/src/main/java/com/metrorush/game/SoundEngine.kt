package com.metrorush.game

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool

class SoundEngine(private val context: Context, private val save: SaveData) {
    private val pool: SoundPool
    private var music: MediaPlayer? = null

    private val sCoin: Int
    private val sSwipe: Int
    private val sJump: Int
    private val sRoll: Int
    private val sLand: Int
    private val sStumble: Int
    private val sCrash: Int
    private val sPowerup: Int
    private val sBoardOn: Int
    private val sBoardBreak: Int
    private val sHorn: Int
    private val sClick: Int
    private val sNewBest: Int

    private var coinStreak = 0
    private var lastCoinMs = 0L

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        pool = SoundPool.Builder().setMaxStreams(10).setAudioAttributes(attrs).build()

        sCoin = load("audio/coin.wav")
        sSwipe = load("audio/swipe.wav")
        sJump = load("audio/jump.wav")
        sRoll = load("audio/roll.wav")
        sLand = load("audio/land.wav")
        sStumble = load("audio/stumble.wav")
        sCrash = load("audio/crash.wav")
        sPowerup = load("audio/powerup.wav")
        sBoardOn = load("audio/board_on.wav")
        sBoardBreak = load("audio/board_break.wav")
        sHorn = load("audio/train_horn.wav")
        sClick = load("audio/ui_click.wav")
        sNewBest = load("audio/new_best.wav")
    }

    private fun load(assetPath: String): Int = try {
        val afd = context.assets.openFd(assetPath)
        val id = pool.load(afd, 1)
        afd.close()
        id
    } catch (_: Exception) {
        0
    }

    private fun play(id: Int, vol: Float = 0.85f, rate: Float = 1.0f) {
        if (!save.sfxEnabled || id == 0) return
        pool.play(id, vol, vol, 1, 0, rate.coerceIn(0.5f, 2.0f))
    }

    fun playCoin() {
        val now = System.currentTimeMillis()
        if (now - lastCoinMs < 650L) {
            coinStreak = (coinStreak + 1).coerceAtMost(10)
        } else {
            coinStreak = 0
        }
        lastCoinMs = now
        val pitch = 1.0f + coinStreak * 0.055f
        play(sCoin, 0.72f, pitch)
    }

    fun playSwipe() = play(sSwipe, 0.55f, 0.96f + (Math.random().toFloat() * 0.12f))
    fun playJump() = play(sJump, 0.68f, 1.0f)
    fun playRoll() = play(sRoll, 0.65f, 1.0f)
    fun playLand() = play(sLand, 0.45f, 1.0f)
    fun playStumble() = play(sStumble, 0.85f, 1.0f)
    fun playCrash() = play(sCrash, 0.95f, 1.0f)
    fun playPowerup() = play(sPowerup, 0.85f, 1.0f)
    fun playBoardOn() = play(sBoardOn, 0.80f, 1.0f)
    fun playBoardBreak() = play(sBoardBreak, 0.92f, 1.0f)
    fun playHorn() = play(sHorn, 0.52f, 0.98f)
    fun playClick() = play(sClick, 0.62f, 1.0f)
    fun playNewBest() = play(sNewBest, 0.85f, 1.0f)

    fun startMusic() {
        if (!save.musicEnabled) {
            stopMusic()
            return
        }
        try {
            if (music == null) {
                val afd = context.assets.openFd("audio/music_loop.wav")
                music = MediaPlayer().apply {
                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    afd.close()
                    isLooping = true
                    setVolume(0.36f, 0.36f)
                    prepare()
                }
            }
            if (music?.isPlaying == false) music?.start()
        } catch (_: Exception) {
        }
    }

    fun pauseMusic() {
        try {
            if (music?.isPlaying == true) music?.pause()
        } catch (_: Exception) {
        }
    }

    fun stopMusic() {
        try {
            music?.stop()
            music?.release()
        } catch (_: Exception) {
        }
        music = null
    }

    fun setMusicVolumeDuck(ducked: Boolean) {
        try {
            val v = if (ducked) 0.16f else 0.36f
            music?.setVolume(v, v)
        } catch (_: Exception) {
        }
    }

    fun release() {
        stopMusic()
        pool.release()
    }
}
