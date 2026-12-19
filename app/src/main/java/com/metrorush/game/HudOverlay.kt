package com.metrorush.game

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private class UiBtn(val id: String, val rect: RectF = RectF())

class HudOverlay(
    context: Context,
    private val world: GameWorld,
    private val save: SaveData,
    private val sound: SoundEngine,
    private val onGl: (() -> Unit) -> Unit
) : View(context) {

    var safeTop = 0f
    var safeBottom = 0f
    var shopOpen = false
    var shopTab = 0 // 0 = Boosts & Board, 1 = Skins

    private val buttons = ArrayList<UiBtn>()
    private val density = context.resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val pStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val pText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val pTextOut = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val rectTmp = RectF()

    init {
        isClickable = false
        isFocusable = false
    }

    private fun btn(id: String, l: Float, t: Float, r: Float, b: Float): RectF {
        val existing = buttons.firstOrNull { it.id == id }
        val rf = existing?.rect ?: RectF().also { buttons.add(UiBtn(id, it)) }
        rf.set(l, t, r, b)
        return rf
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            return hasInteractiveOverlay() || buttons.any { it.rect.contains(x, y) }
        }
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            for (b in buttons.toList()) {
                if (b.rect.contains(x, y)) {
                    handleButton(b.id)
                    return true
                }
            }
            return hasInteractiveOverlay()
        }
        return hasInteractiveOverlay()
    }

    private fun hasInteractiveOverlay(): Boolean {
        return shopOpen || world.state == GameState.TITLE || world.state == GameState.PAUSED || world.state == GameState.GAMEOVER
    }

    private fun handleButton(id: String) {
        when (id) {
            "play" -> {
                shopOpen = false
                onGl { world.startNewRun() }
            }
            "shop" -> {
                sound.playClick()
                shopOpen = true
            }
            "shop_close" -> {
                sound.playClick()
                shopOpen = false
            }
            "tab_boosts" -> {
                sound.playClick()
                shopTab = 0
            }
            "tab_skins" -> {
                sound.playClick()
                shopTab = 1
            }
            "buy_board" -> {
                if (save.coins >= SaveData.HOVERBOARD_COST) {
                    save.coins -= SaveData.HOVERBOARD_COST
                    save.hoverboards += 1
                    sound.playPowerup()
                } else sound.playStumble()
            }
            "upg_magnet" -> buyUpgrade(SaveData.UPG_MAGNET)
            "upg_jetpack" -> buyUpgrade(SaveData.UPG_JETPACK)
            "upg_sneakers" -> buyUpgrade(SaveData.UPG_SNEAKERS)
            "upg_multiplier" -> buyUpgrade(SaveData.UPG_MULTIPLIER)
            "music" -> {
                save.musicEnabled = !save.musicEnabled
                sound.playClick()
                if (save.musicEnabled) sound.startMusic() else sound.stopMusic()
            }
            "sfx" -> {
                save.sfxEnabled = !save.sfxEnabled
                sound.playClick()
            }
            "pause" -> onGl { world.togglePause() }
            "resume" -> onGl { world.togglePause() }
            "restart" -> {
                shopOpen = false
                onGl { world.startNewRun() }
            }
            "home" -> {
                shopOpen = false
                onGl { world.goHome() }
            }
            "board" -> onGl { world.activateHoverboard() }
            else -> if (id.startsWith("skin_")) {
                val sid = id.removePrefix("skin_").toIntOrNull() ?: return
                val skin = SaveData.SKINS.firstOrNull { it.id == sid } ?: return
                if (save.isSkinUnlocked(sid)) {
                    save.selectedSkin = sid
                    sound.playClick()
                } else if (save.coins >= skin.price) {
                    save.coins -= skin.price
                    save.unlockSkin(sid)
                    save.selectedSkin = sid
                    sound.playPowerup()
                } else {
                    sound.playStumble()
                }
            }
        }
        invalidate()
    }

    private fun buyUpgrade(key: String) {
        val lvl = save.getUpgradeLevel(key)
        if (lvl >= 5) return
        val cost = save.upgradeCost(key)
        if (save.coins >= cost) {
            save.coins -= cost
            save.setUpgradeLevel(key, lvl + 1)
            sound.playPowerup()
        } else {
            sound.playStumble()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        buttons.clear()
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Speed lines during high speed / jetpack!
        if (world.state == GameState.PLAYING && (world.speed > 25f || world.jetpackTimer > 0f)) {
            drawSpeedLines(canvas, w, h)
        }
        // Red hurt vignette on stumble / crash
        if (world.hurtFlash > 0.02f) {
            val a = (world.hurtFlash * 115f).toInt().coerceIn(0, 140)
            pFill.shader = RadialGradient(
                w * 0.5f, h * 0.5f, max(w, h) * 0.65f,
                intArrayOf(Color.TRANSPARENT, Color.argb(a, 255, 36, 42)),
                floatArrayOf(0.55f, 1.0f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, h, pFill)
            pFill.shader = null
        }

        if (shopOpen) {
            drawShopModal(canvas, w, h)
            return
        }

        when (world.state) {
            GameState.TITLE -> drawTitleOverlay(canvas, w, h)
            GameState.PLAYING -> drawGameplayHud(canvas, w, h)
            GameState.PAUSED -> {
                drawGameplayHud(canvas, w, h)
                drawPauseOverlay(canvas, w, h)
            }
            GameState.COUNTDOWN -> {
                drawGameplayHud(canvas, w, h)
                drawCountdown(canvas, w, h)
            }
            GameState.GAMEOVER -> drawGameOverOverlay(canvas, w, h)
        }
    }

    private fun drawSpeedLines(c: Canvas, w: Float, h: Float) {
        val inten = if (world.jetpackTimer > 0f) 0.55f else ((world.speed - 25f) / 14f).coerceIn(0f, 0.45f)
        pStroke.color = Color.argb((inten * 150).toInt(), 255, 255, 255)
        pStroke.strokeWidth = dp(2.2f)
        val cx = w * 0.5f; val cy = h * 0.44f
        val count = 14
        for (i in 0 until count) {
            val ang = (i.toFloat() / count) * 6.283f + world.time * 0.4f
            val r0 = min(w, h) * (0.48f + ((world.time * 5f + i * 0.37f) % 0.14f))
            val r1 = max(w, h) * 0.72f
            c.drawLine(
                cx + cos(ang) * r0, cy + sin(ang) * r0,
                cx + cos(ang) * r1, cy + sin(ang) * r1, pStroke
            )
        }
    }

    private fun drawTitleOverlay(c: Canvas, w: Float, h: Float) {
        val top = max(dp(18f), safeTop + dp(10f))
        val bot = max(dp(22f), safeBottom + dp(12f))

        // Top bar: Best badge + Coins badge + Sound toggles
        drawPillBadge(c, dp(14f), top, dp(116f), dp(38f), "BEST ${save.bestScore}", 0xFF1A2540.toInt(), 0xFFFFE042.toInt(), 14f)
        drawCoinPill(c, dp(138f), top, dp(102f), dp(38f), save.coins)

        val sq = dp(38f)
        val musR = btn("music", w - dp(14f) - sq, top, w - dp(14f), top + sq)
        drawRoundBtn(c, musR, if (save.musicEnabled) 0xFF1EA8F0.toInt() else 0xFF5A6478.toInt(), if (save.musicEnabled) "♫" else "✕", 18f)
        val sfxR = btn("sfx", musR.left - dp(8f) - sq, top, musR.left - dp(8f), top + sq)
        drawRoundBtn(c, sfxR, if (save.sfxEnabled) 0xFF28C76F.toInt() else 0xFF5A6478.toInt(), if (save.sfxEnabled) "♪" else "✕", 18f)

        // Punchy tilted Arcade Logo!
        c.save()
        c.translate(w * 0.5f, top + dp(98f))
        c.rotate(-4.5f)
        drawOutlinedText(c, "METRO", 0f, 0f, dp(60f), 0xFFFFE03A.toInt(), 0xFF122347.toInt(), dp(9f))
        drawOutlinedText(c, "RUSH", 0f, dp(52f), dp(66f), 0xFF00ECFF.toInt(), 0xFF122347.toInt(), dp(9f))
        c.restore()

        // Bottom Controls: PLAY + SHOP + subtle swipe hint!
        val pulse = 1f + sin(world.time * 4.5f) * 0.032f
        val playW = min(w * 0.68f, dp(264f)) * pulse
        val playH = dp(62f) * pulse
        val playY = h - bot - dp(104f)
        val playR = btn("play", (w - playW) * 0.5f, playY - playH * 0.5f, (w + playW) * 0.5f, playY + playH * 0.5f)
        drawGlossyButton(c, playR, "TAP TO PLAY", 0xFF22D45A.toInt(), 0xFF139E40.toInt(), 0xFF0A4D22.toInt(), 23f)

        val shopW = min(w * 0.44f, dp(168f))
        val shopH = dp(46f)
        val shopY = playY + playH * 0.5f + dp(34f)
        val shopR = btn("shop", (w - shopW) * 0.5f, shopY - shopH * 0.5f, (w + shopW) * 0.5f, shopY + shopH * 0.5f)
        drawGlossyButton(c, shopR, "SHOP & SKINS", 0xFFFF9F1C.toInt(), 0xFFE36B00.toInt(), 0xFF6B2D00.toInt(), 15f)

        // Small swipe hint pill
        drawOutlinedText(c, "SWIPE TO DODGE  •  DOUBLE-TAP BOARD", w * 0.5f, h - bot - dp(6f), dp(11.5f), 0xFFF2F6FF.toInt(), 0xAA0C1730.toInt(), dp(3f))
    }

    private fun drawGameplayHud(c: Canvas, w: Float, h: Float) {
        val top = max(dp(14f), safeTop + dp(8f))
        val bot = max(dp(18f), safeBottom + dp(10f))

        // Pause button (top left)
        val pq = dp(42f)
        val pauseR = btn("pause", dp(14f), top, dp(14f) + pq, top + pq)
        drawRoundBtn(c, pauseR, 0xCC14223E.toInt(), "❚❚", 15f)

        // Score & Multiplier (top right, tightly paired!)
        val mult = world.activeScoreMultiplier()
        val scoreStr = String.format("%06d", world.score)
        pText.textSize = dp(28f)
        pText.textAlign = Paint.Align.RIGHT
        pTextOut.textSize = dp(28f)
        pTextOut.textAlign = Paint.Align.RIGHT
        pTextOut.strokeWidth = dp(5f)
        pTextOut.color = 0xFF0E1A33.toInt()
        c.drawText(scoreStr, w - dp(16f), top + dp(28f), pTextOut)
        pText.color = 0xFFFFFFFF.toInt()
        c.drawText(scoreStr, w - dp(16f), top + dp(28f), pText)
        val scoreW = pText.measureText(scoreStr)
        pText.textAlign = Paint.Align.CENTER
        pTextOut.textAlign = Paint.Align.CENTER

        // Multiplier chip neatly hugged beside score!
        drawPillBadge(
            c, w - dp(16f) - scoreW - dp(50f), top + dp(4f), dp(42f), dp(26f),
            "x$mult",
            if (world.multiplierTimer > 0f) 0xFFFFD43B.toInt() else 0xDD1C2C4E.toInt(),
            if (world.multiplierTimer > 0f) 0xFF141E30.toInt() else 0xFF66EAFF.toInt(),
            13f
        )

        // Run coins right below score!
        drawCoinPill(c, w - dp(114f), top + dp(38f), dp(98f), dp(30f), world.runCoins)

        // Active Power-Up timer pills on left edge
        var py = top + dp(62f)
        if (world.hoverboardTimer > 0f) py = drawPowerBar(c, dp(14f), py, "BOARD", world.hoverboardTimer / 30f, 0xFF00F0FF.toInt())
        if (world.magnetTimer > 0f) py = drawPowerBar(c, dp(14f), py, "MAGNET", world.magnetTimer / max(1f, world.magnetMax), 0xFFFF476F.toInt())
        if (world.jetpackTimer > 0f) py = drawPowerBar(c, dp(14f), py, "JETPACK", world.jetpackTimer / max(1f, world.jetpackMax), 0xFFFFAE00.toInt())
        if (world.sneakersTimer > 0f) py = drawPowerBar(c, dp(14f), py, "JUMP+", world.sneakersTimer / max(1f, world.sneakersMax), 0xFF52FF4D.toInt())
        if (world.multiplierTimer > 0f) drawPowerBar(c, dp(14f), py, "2X", world.multiplierTimer / max(1f, world.multiplierMax), 0xFFFFE042.toInt())

        // Hoverboard quick button (bottom right!)
        val bSize = dp(60f)
        val bx = w - dp(16f) - bSize
        val by = h - bot - bSize - dp(8f)
        val boardR = btn("board", bx, by, bx + bSize, by + bSize)
        val activeCol = when {
            world.hoverboardTimer > 0f -> 0xFF00F0FF.toInt()
            save.hoverboards > 0 -> 0xCC1E3A6D.toInt()
            else -> 0x99384256.toInt()
        }
        pFill.color = activeCol
        c.drawCircle(boardR.centerX(), boardR.centerY(), bSize * 0.5f, pFill)
        pStroke.color = if (world.hoverboardTimer > 0f) 0xFFFFFFFF.toInt() else 0xFF00E5FF.toInt()
        pStroke.strokeWidth = dp(3f)
        c.drawCircle(boardR.centerX(), boardR.centerY(), bSize * 0.5f, pStroke)
        drawOutlinedText(c, "◈", boardR.centerX(), boardR.centerY() + dp(3f), dp(22f), 0xFFFFFFFF.toInt(), 0xFF0B1E33.toInt(), dp(3f))
        drawOutlinedText(c, "${save.hoverboards}", boardR.centerX(), boardR.centerY() + dp(21f), dp(13f), 0xFFFFE042.toInt(), 0xFF0B1E33.toInt(), dp(3f))

        // Floating event popups
        val pops = synchronized(world.popups) { world.popups.toList() }
        for (idx in pops.indices) {
            val pop = pops[idx]
            val t = pop.age / pop.life
            val alpha = ((1f - t * t) * 255f).toInt().coerceIn(0, 255)
            val rise = dp(48f) * t
            val sc = if (t < 0.15f) 0.7f + (t / 0.15f) * 0.45f else 1.0f
            val y = h * 0.30f - idx * dp(30f) - rise
            c.save()
            c.translate(w * 0.5f, y)
            c.scale(sc, sc)
            val cCol = Color.argb(alpha, Color.red(pop.color), Color.green(pop.color), Color.blue(pop.color))
            val oCol = Color.argb(alpha, 12, 20, 42)
            drawOutlinedText(c, pop.text, 0f, 0f, dp(26f), cCol, oCol, dp(6f))
            c.restore()
        }
    }

    private fun drawPowerBar(c: Canvas, x: Float, y: Float, label: String, frac: Float, col: Int): Float {
        val bw = dp(104f); val bh = dp(24f)
        rectTmp.set(x, y, x + bw, y + bh)
        pFill.color = 0xCC111C33.toInt()
        c.drawRoundRect(rectTmp, dp(12f), dp(12f), pFill)
        val fillW = (bw - dp(6f)) * frac.coerceIn(0f, 1f)
        if (fillW > 0f) {
            rectTmp.set(x + dp(3f), y + dp(3f), x + dp(3f) + fillW, y + bh - dp(3f))
            pFill.color = col
            c.drawRoundRect(rectTmp, dp(9f), dp(9f), pFill)
        }
        drawOutlinedText(c, label, x + bw * 0.5f, y + dp(17f), dp(11.5f), 0xFFFFFFFF.toInt(), 0xCC0D182E.toInt(), dp(3f))
        return y + bh + dp(6f)
    }

    private fun drawPauseOverlay(c: Canvas, w: Float, h: Float) {
        c.drawColor(0x990A1326.toInt())
        val cw = min(w * 0.80f, dp(300f))
        val ch = dp(270f)
        val card = RectF((w - cw) * 0.5f, (h - ch) * 0.5f, (w + cw) * 0.5f, (h + ch) * 0.5f)
        drawCard(c, card, "PAUSED")
        val bw = cw - dp(48f); val bh = dp(48f); val bx = card.left + dp(24f)
        drawGlossyButton(c, btn("resume", bx, card.top + dp(78f), bx + bw, card.top + dp(78f) + bh), "RESUME", 0xFF22D45A.toInt(), 0xFF139E40.toInt(), 0xFF0A4D22.toInt(), 18f)
        drawGlossyButton(c, btn("restart", bx, card.top + dp(138f), bx + bw, card.top + dp(138f) + bh), "RESTART", 0xFF1EA8F0.toInt(), 0xFF0C7BC7.toInt(), 0xFF073E66.toInt(), 18f)
        drawGlossyButton(c, btn("home", bx, card.top + dp(198f), bx + bw, card.top + dp(198f) + bh), "HOME", 0xFFFF9F1C.toInt(), 0xFFE36B00.toInt(), 0xFF6B2D00.toInt(), 18f)
    }

    private fun drawCountdown(c: Canvas, w: Float, h: Float) {
        c.drawColor(0x55081122)
        val num = when {
            world.countdownTimer > 1.4f -> "3"
            world.countdownTimer > 0.7f -> "2"
            else -> "1"
        }
        drawOutlinedText(c, num, w * 0.5f, h * 0.48f, dp(86f), 0xFFFFE042.toInt(), 0xFF102040.toInt(), dp(12f))
    }

    private fun drawGameOverOverlay(c: Canvas, w: Float, h: Float) {
        c.drawColor(0x99081020.toInt())
        val cw = min(w * 0.86f, dp(330f))
        val ch = dp(380f)
        val card = RectF((w - cw) * 0.5f, (h - ch) * 0.5f, (w + cw) * 0.5f, (h + ch) * 0.5f)
        drawCard(c, card, world.gameOverReason)

        var y = card.top + dp(74f)
        if (world.newBestPlayed) {
            drawPillBadge(c, w * 0.5f - dp(68f), y - dp(12f), dp(136f), dp(28f), "★ NEW BEST ★", 0xFFFFD43B.toInt(), 0xFF182238.toInt(), 13f)
            y += dp(28f)
        }
        drawStatRow(c, card.left + dp(28f), card.right - dp(28f), y + dp(16f), "SCORE", "${world.score}", 0xFFFFFFFF.toInt())
        drawStatRow(c, card.left + dp(28f), card.right - dp(28f), y + dp(52f), "BEST", "${save.bestScore}", 0xFFFFE042.toInt())
        drawStatRow(c, card.left + dp(28f), card.right - dp(28f), y + dp(88f), "DISTANCE", "${world.distance.toInt()} m", 0xFF6EF0FF.toInt())
        drawStatRow(c, card.left + dp(28f), card.right - dp(28f), y + dp(124f), "COINS", "+${world.runCoins}", 0xFFFFD43B.toInt())

        val bw = cw - dp(48f); val bh = dp(52f); val bx = card.left + dp(24f)
        drawGlossyButton(c, btn("restart", bx, card.bottom - dp(136f), bx + bw, card.bottom - dp(136f) + bh), "PLAY AGAIN", 0xFF22D45A.toInt(), 0xFF139E40.toInt(), 0xFF0A4D22.toInt(), 20f)
        val half = (bw - dp(12f)) * 0.5f
        drawGlossyButton(c, btn("shop", bx, card.bottom - dp(72f), bx + half, card.bottom - dp(72f) + dp(46f)), "SHOP", 0xFFFF9F1C.toInt(), 0xFFE36B00.toInt(), 0xFF6B2D00.toInt(), 16f)
        drawGlossyButton(c, btn("home", bx + half + dp(12f), card.bottom - dp(72f), bx + bw, card.bottom - dp(72f) + dp(46f)), "HOME", 0xFF1EA8F0.toInt(), 0xFF0C7BC7.toInt(), 0xFF073E66.toInt(), 16f)
    }

    private fun drawShopModal(c: Canvas, w: Float, h: Float) {
        c.drawColor(0xAA071022.toInt())
        val cw = min(w * 0.90f, dp(356f))
        val ch = min(h * 0.78f, dp(520f))
        val card = RectF((w - cw) * 0.5f, (h - ch) * 0.5f, (w + cw) * 0.5f, (h + ch) * 0.5f)
        drawCardHeaderLeft(c, card, "SHOP")

        // Coin bank top-right inside shop (zero overlap!)
        drawCoinPill(c, card.right - dp(116f), card.top + dp(15f), dp(100f), dp(32f), save.coins)

        // Tabs
        val tabW = (cw - dp(40f)) * 0.5f
        val ty = card.top + dp(62f)
        val t0 = btn("tab_boosts", card.left + dp(16f), ty, card.left + dp(16f) + tabW, ty + dp(38f))
        val t1 = btn("tab_skins", t0.right + dp(8f), ty, card.right - dp(16f), ty + dp(38f))
        drawGlossyButton(c, t0, "BOOSTS", if (shopTab == 0) 0xFF00C2FF.toInt() else 0xFF324364.toInt(), if (shopTab == 0) 0xFF0082C8.toInt() else 0xFF22304A.toInt(), 0xFF0A162E.toInt(), 14f)
        drawGlossyButton(c, t1, "SKINS", if (shopTab == 1) 0xFFFF4D8D.toInt() else 0xFF324364.toInt(), if (shopTab == 1) 0xFFD9266A.toInt() else 0xFF22304A.toInt(), 0xFF0A162E.toInt(), 14f)

        var y = ty + dp(52f)
        val rowW = cw - dp(32f)
        val rx = card.left + dp(16f)

        if (shopTab == 0) {
            // Hoverboard consumable
            drawShopBoostRow(c, rx, y, rowW, "buy_board", "HOVERBOARD", "Own: ${save.hoverboards}", -1, "${SaveData.HOVERBOARD_COST}", 0xFF00F0FF.toInt())
            y += dp(64f)
            drawShopBoostRow(c, rx, y, rowW, "upg_magnet", "COIN MAGNET", "Pull radius", save.getUpgradeLevel(SaveData.UPG_MAGNET), priceStr(SaveData.UPG_MAGNET), 0xFFFF476F.toInt())
            y += dp(64f)
            drawShopBoostRow(c, rx, y, rowW, "upg_jetpack", "JETPACK", "Sky duration", save.getUpgradeLevel(SaveData.UPG_JETPACK), priceStr(SaveData.UPG_JETPACK), 0xFFFFAE00.toInt())
            y += dp(64f)
            drawShopBoostRow(c, rx, y, rowW, "upg_sneakers", "SUPER JUMP", "Shoe duration", save.getUpgradeLevel(SaveData.UPG_SNEAKERS), priceStr(SaveData.UPG_SNEAKERS), 0xFF52FF4D.toInt())
            y += dp(64f)
            drawShopBoostRow(c, rx, y, rowW, "upg_multiplier", "SCORE MULTI", "Base x${save.getUpgradeLevel(SaveData.UPG_MULTIPLIER)}", save.getUpgradeLevel(SaveData.UPG_MULTIPLIER), priceStr(SaveData.UPG_MULTIPLIER), 0xFFFFE042.toInt())
        } else {
            for (skin in SaveData.SKINS) {
                val owned = save.isSkinUnlocked(skin.id)
                val equipped = save.selectedSkin == skin.id
                rectTmp.set(rx, y, rx + rowW, y + dp(60f))
                pFill.color = if (equipped) 0xFF20486E.toInt() else 0xFF192744.toInt()
                c.drawRoundRect(rectTmp, dp(14f), dp(14f), pFill)
                pStroke.color = if (equipped) 0xFF00F0FF.toInt() else 0xFF39507A.toInt()
                pStroke.strokeWidth = dp(2.5f)
                c.drawRoundRect(rectTmp, dp(14f), dp(14f), pStroke)
                // Swatch circle
                pFill.color = skin.hexSwatch
                c.drawCircle(rx + dp(30f), y + dp(30f), dp(17f), pFill)
                pStroke.color = Color.WHITE; pStroke.strokeWidth = dp(2.5f)
                c.drawCircle(rx + dp(30f), y + dp(30f), dp(17f), pStroke)
                // Name
                pText.textAlign = Paint.Align.LEFT; pText.textSize = dp(16f); pText.color = Color.WHITE
                c.drawText(skin.name, rx + dp(58f), y + dp(36f), pText)
                pText.textAlign = Paint.Align.CENTER
                // Action button
                val br = btn("skin_${skin.id}", rx + rowW - dp(104f), y + dp(11f), rx + rowW - dp(10f), y + dp(49f))
                val label = when {
                    equipped -> "EQUIPPED"
                    owned -> "EQUIP"
                    else -> "● ${skin.price}"
                }
                val topC = when {
                    equipped -> 0xFF00D4FF.toInt()
                    owned -> 0xFF22D45A.toInt()
                    save.coins >= skin.price -> 0xFFFFB703.toInt()
                    else -> 0xFF4D5870.toInt()
                }
                drawGlossyButton(c, br, label, topC, darken(topC), 0xFF0A1426.toInt(), 12.5f)
                y += dp(70f)
            }
        }

        // Close button
        val closeR = btn("shop_close", w * 0.5f - dp(80f), card.bottom - dp(56f), w * 0.5f + dp(80f), card.bottom - dp(12f))
        drawGlossyButton(c, closeR, "DONE", 0xFF22D45A.toInt(), 0xFF139E40.toInt(), 0xFF0A4D22.toInt(), 17f)
    }

    private fun priceStr(key: String): String {
        val c = save.upgradeCost(key)
        return if (c == 0) "MAX" else "$c"
    }

    private fun drawShopBoostRow(
        c: Canvas, x: Float, y: Float, w: Float, id: String,
        title: String, sub: String, level: Int, priceText: String, accent: Int
    ) {
        rectTmp.set(x, y, x + w, y + dp(54f))
        pFill.color = 0xFF192744.toInt()
        c.drawRoundRect(rectTmp, dp(13f), dp(13f), pFill)
        pStroke.color = 0xFF344A74.toInt(); pStroke.strokeWidth = dp(1.8f)
        c.drawRoundRect(rectTmp, dp(13f), dp(13f), pStroke)

        pFill.color = accent
        c.drawRoundRect(RectF(x + dp(6f), y + dp(8f), x + dp(13f), y + dp(46f)), dp(4f), dp(4f), pFill)

        pText.textAlign = Paint.Align.LEFT
        pText.textSize = dp(14f); pText.color = Color.WHITE
        c.drawText(title, x + dp(22f), y + dp(23f), pText)
        pText.textSize = dp(11f); pText.color = 0xFFB0C4E8.toInt()
        c.drawText(sub, x + dp(22f), y + dp(39f), pText)

        // Upgrade pips
        if (level in 1..5) {
            for (i in 0..4) {
                val px = x + dp(104f) + i * dp(16f)
                pFill.color = if (i < level) accent else 0xFF2D3C5C.toInt()
                c.drawRoundRect(RectF(px, y + dp(30f), px + dp(12f), y + dp(41f)), dp(3f), dp(3f), pFill)
            }
        }
        pText.textAlign = Paint.Align.CENTER
        val br = btn(id, x + w - dp(92f), y + dp(10f), x + w - dp(8f), y + dp(44f))
        val isMax = priceText == "MAX"
        val costVal = priceText.toIntOrNull() ?: 0
        val col = when {
            isMax -> 0xFF3A4966.toInt()
            save.coins >= costVal -> 0xFFFFB703.toInt()
            else -> 0xFF4D5870.toInt()
        }
        drawGlossyButton(c, br, if (isMax) "MAX" else "● $priceText", col, darken(col), 0xFF0A1426.toInt(), 12.5f)
    }

    private fun drawCard(c: Canvas, rect: RectF, title: String) {
        pFill.color = 0xEE142340.toInt()
        c.drawRoundRect(rect, dp(22f), dp(22f), pFill)
        pStroke.color = 0xFF00D4FF.toInt()
        pStroke.strokeWidth = dp(4f)
        c.drawRoundRect(rect, dp(22f), dp(22f), pStroke)
        drawOutlinedText(c, title, rect.centerX(), rect.top + dp(42f), dp(26f), 0xFFFFE042.toInt(), 0xFF0A1428.toInt(), dp(5f))
    }

    private fun drawCardHeaderLeft(c: Canvas, rect: RectF, title: String) {
        pFill.color = 0xEE142340.toInt()
        c.drawRoundRect(rect, dp(22f), dp(22f), pFill)
        pStroke.color = 0xFF00D4FF.toInt()
        pStroke.strokeWidth = dp(4f)
        c.drawRoundRect(rect, dp(22f), dp(22f), pStroke)
        pText.textAlign = Paint.Align.LEFT
        pTextOut.textAlign = Paint.Align.LEFT
        drawOutlinedText(c, title, rect.left + dp(22f), rect.top + dp(41f), dp(26f), 0xFFFFE042.toInt(), 0xFF0A1428.toInt(), dp(5f))
        pText.textAlign = Paint.Align.CENTER
        pTextOut.textAlign = Paint.Align.CENTER
    }

    private fun drawStatRow(c: Canvas, left: Float, right: Float, y: Float, label: String, value: String, vCol: Int) {
        pText.textAlign = Paint.Align.LEFT; pText.textSize = dp(16f); pText.color = 0xFFAEC4E8.toInt()
        c.drawText(label, left, y, pText)
        pText.textAlign = Paint.Align.RIGHT; pText.textSize = dp(20f); pText.color = vCol
        c.drawText(value, right, y, pText)
        pText.textAlign = Paint.Align.CENTER
    }

    private fun drawPillBadge(c: Canvas, x: Float, y: Float, w: Float, h: Float, text: String, bg: Int, fg: Int, sp: Float) {
        rectTmp.set(x, y, x + w, y + h)
        pFill.color = bg
        c.drawRoundRect(rectTmp, h * 0.5f, h * 0.5f, pFill)
        pStroke.color = 0x88FFFFFF.toInt(); pStroke.strokeWidth = dp(1.8f)
        c.drawRoundRect(rectTmp, h * 0.5f, h * 0.5f, pStroke)
        pText.textSize = dp(sp); pText.color = fg
        c.drawText(text, rectTmp.centerX(), rectTmp.centerY() + dp(sp * 0.34f), pText)
    }

    private fun drawCoinPill(c: Canvas, x: Float, y: Float, w: Float, h: Float, amount: Int) {
        rectTmp.set(x, y, x + w, y + h)
        pFill.color = 0xCC14223E.toInt()
        c.drawRoundRect(rectTmp, h * 0.5f, h * 0.5f, pFill)
        pStroke.color = 0xFFFFD43B.toInt(); pStroke.strokeWidth = dp(2f)
        c.drawRoundRect(rectTmp, h * 0.5f, h * 0.5f, pStroke)
        val cx = x + h * 0.5f; val cy = y + h * 0.5f
        pFill.color = 0xFFFFD43B.toInt()
        c.drawCircle(cx, cy, h * 0.34f, pFill)
        pFill.color = 0xFFFFF3BF.toInt()
        c.drawCircle(cx, cy, h * 0.20f, pFill)
        pText.textAlign = Paint.Align.CENTER
        pText.textSize = dp(14f); pText.color = Color.WHITE
        c.drawText("$amount", x + h * 0.55f + (w - h * 0.65f) * 0.5f, cy + dp(5f), pText)
    }

    private fun drawRoundBtn(c: Canvas, r: RectF, bg: Int, sym: String, sp: Float) {
        pFill.color = bg
        c.drawRoundRect(r, dp(12f), dp(12f), pFill)
        pStroke.color = 0xCCFFFFFF.toInt(); pStroke.strokeWidth = dp(2f)
        c.drawRoundRect(r, dp(12f), dp(12f), pStroke)
        pText.textSize = dp(sp); pText.color = Color.WHITE
        c.drawText(sym, r.centerX(), r.centerY() + dp(sp * 0.34f), pText)
    }

    private fun drawGlossyButton(c: Canvas, r: RectF, text: String, topCol: Int, botCol: Int, shadowCol: Int, sp: Float) {
        val rad = min(dp(16f), r.height() * 0.42f)
        // 3D bottom lip
        rectTmp.set(r.left, r.top + dp(4f), r.right, r.bottom + dp(4f))
        pFill.color = shadowCol
        c.drawRoundRect(rectTmp, rad, rad, pFill)
        // Gradient body
        pFill.shader = LinearGradient(0f, r.top, 0f, r.bottom, topCol, botCol, Shader.TileMode.CLAMP)
        c.drawRoundRect(r, rad, rad, pFill)
        pFill.shader = null
        // Top highlight sheen
        rectTmp.set(r.left + dp(6f), r.top + dp(3f), r.right - dp(6f), r.centerY() - dp(1f))
        pFill.color = 0x3AFFFFFF
        c.drawRoundRect(rectTmp, rad * 0.7f, rad * 0.7f, pFill)
        // Border
        pStroke.color = 0xCCFFFFFF.toInt(); pStroke.strokeWidth = dp(2.2f)
        c.drawRoundRect(r, rad, rad, pStroke)
        drawOutlinedText(c, text, r.centerX(), r.centerY() + dp(sp * 0.34f), dp(sp), 0xFFFFFFFF.toInt(), 0xCC0A182E.toInt(), dp(3.5f))
    }

    private fun drawOutlinedText(c: Canvas, text: String, x: Float, y: Float, size: Float, fill: Int, stroke: Int, strokeW: Float) {
        pTextOut.textSize = size; pTextOut.color = stroke; pTextOut.strokeWidth = strokeW
        pText.textSize = size; pText.color = fill
        c.drawText(text, x, y, pTextOut)
        c.drawText(text, x, y, pText)
    }

    private fun darken(col: Int): Int {
        val r = (Color.red(col) * 0.72f).toInt()
        val g = (Color.green(col) * 0.72f).toInt()
        val b = (Color.blue(col) * 0.72f).toInt()
        return Color.rgb(r, g, b)
    }
}
