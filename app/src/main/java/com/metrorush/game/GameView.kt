package com.metrorush.game

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.KeyEvent
import android.view.MotionEvent
import kotlin.math.abs

class GameView(
    context: Context,
    val world: GameWorld,
    hudCallback: () -> Unit
) : GLSurfaceView(context) {

    val renderer: GameRenderer

    private val swipeThresholdPx = 28f * context.resources.displayMetrics.density
    private var downX = 0f
    private var downY = 0f
    private var swipeFired = false
    private var lastTapMs = 0L

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        preserveEGLContextOnPause = true
        renderer = GameRenderer(context, world, hudCallback)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
        isFocusable = true
        isFocusableInTouchMode = true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                swipeFired = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!swipeFired) {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    if (abs(dx) >= swipeThresholdPx || abs(dy) >= swipeThresholdPx) {
                        swipeFired = true
                        if (abs(dx) > abs(dy)) {
                            if (dx > 0f) queueEvent { world.swipeRight() }
                            else queueEvent { world.swipeLeft() }
                        } else {
                            if (dy < 0f) queueEvent { world.swipeUp() }
                            else queueEvent { world.swipeDown() }
                        }
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!swipeFired && world.state == GameState.PLAYING) {
                    val now = System.currentTimeMillis()
                    if (now - lastTapMs < 310L) {
                        queueEvent { world.activateHoverboard() }
                        lastTapMs = 0L
                    } else {
                        lastTapMs = now
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A -> {
                queueEvent { world.swipeLeft() }; return true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D -> {
                queueEvent { world.swipeRight() }; return true
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> {
                queueEvent { world.swipeUp() }; return true
            }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S -> {
                queueEvent { world.swipeDown() }; return true
            }
            KeyEvent.KEYCODE_SPACE -> {
                queueEvent {
                    if (world.state == GameState.PLAYING) world.activateHoverboard()
                    else if (world.state == GameState.TITLE || world.state == GameState.GAMEOVER) world.startNewRun()
                }
                return true
            }
            KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_ESCAPE -> {
                queueEvent { world.togglePause() }; return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}
