package com.metrorush.game

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout

class MainActivity : Activity() {
    private lateinit var save: SaveData
    private lateinit var sound: SoundEngine
    private lateinit var world: GameWorld
    private lateinit var gameView: GameView
    private lateinit var hud: HudOverlay

    private var lastHudPostMs = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        save = SaveData(this)
        sound = SoundEngine(this, save)
        world = GameWorld(save, sound)
        world.vibrateCallback = { pulseVibe() }

        hud = HudOverlay(this, world, save, sound) { action ->
            gameView.queueEvent(action)
        }
        gameView = GameView(this, world) {
            val now = System.currentTimeMillis()
            if (now - lastHudPostMs >= 32L) { // ~30 Hz UI redraw keeps GL thread ultra fast!
                lastHudPostMs = now
                hud.postInvalidateOnAnimation()
            }
        }

        val root = FrameLayout(this)
        root.addView(
            gameView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        root.addView(
            hud,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        setContentView(root)

        applyImmersiveAndInsets(root)
        gameView.requestFocus()
    }

    private fun applyImmersiveAndInsets(root: View) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let { ctrl ->
                ctrl.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                ctrl.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
            root.setOnApplyWindowInsetsListener { _, insets ->
                val cut = insets.getInsets(WindowInsets.Type.displayCutout())
                hud.safeTop = cut.top.toFloat()
                hud.safeBottom = cut.bottom.toFloat()
                insets
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                )
        }
    }

    private fun pulseVibe() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.vibrate(VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    v.vibrate(45)
                }
            }
        } catch (_: Exception) {
        }
    }

    override fun onResume() {
        super.onResume()
        gameView.onResume()
        sound.startMusic()
        sound.setMusicVolumeDuck(world.state != GameState.PLAYING)
        applyImmersiveAndInsets(window.decorView)
    }

    override fun onPause() {
        super.onPause()
        gameView.onPause()
        sound.pauseMusic()
        if (world.state == GameState.PLAYING) {
            gameView.queueEvent {
                if (world.state == GameState.PLAYING) world.togglePause()
            }
            hud.postInvalidate()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        sound.release()
    }
}
