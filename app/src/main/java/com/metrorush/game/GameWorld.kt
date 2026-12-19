package com.metrorush.game

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class GameState { TITLE, PLAYING, PAUSED, COUNTDOWN, GAMEOVER }
enum class ObstacleKind { TRAIN, TRAIN_RAMP, BARRIER_JUMP, BARRIER_ROLL, BARRIER_FULL }
enum class PowerType { MAGNET, JETPACK, SNEAKERS, MULTIPLIER }

class Obstacle(
    var kind: ObstacleKind,
    var lane: Int,
    var z: Float,
    var length: Float,
    var height: Float,
    var movingSpeed: Float,    // >0 means oncoming express train moving toward +Z
    var colorIdx: Int,
    var hornPlayed: Boolean = false,
    var alive: Boolean = true
)

class Pickup(
    var isCoin: Boolean,
    var powerType: PowerType = PowerType.MAGNET,
    var lane: Int,
    var x: Float,
    var y: Float,
    var z: Float,
    var baseY: Float,
    var collected: Boolean = false,
    var magnetPull: Boolean = false
)

class Particle(
    var alive: Boolean = false,
    var x: Float = 0f, var y: Float = 0f, var z: Float = 0f,
    var vx: Float = 0f, var vy: Float = 0f, var vz: Float = 0f,
    var age: Float = 0f, var life: Float = 0.5f,
    var size: Float = 0.3f,
    var r: Float = 1f, var g: Float = 1f, var b: Float = 1f,
    var additive: Boolean = true,
    var gravity: Float = 0f
)

class FloatingPopup(val text: String, val color: Int, var age: Float = 0f, val life: Float = 1.1f)

class GameWorld(val save: SaveData, val sound: SoundEngine) {
    companion object {
        val LANE_X = floatArrayOf(-2.4f, 0.0f, 2.4f)
        const val LANE_WIDTH = 2.4f
        const val TRAIN_LEN = 12.0f
        const val TRAIN_HEIGHT = 2.95f
        const val RAMP_LEN = 12.0f       // +6.0 tip -> +1.0 top -> -6.0 rear
        const val RAMP_SLOPE_LEN = 5.0f  // from local +6.0 down to +1.0
        const val GRAVITY = 42.0f
        const val JUMP_VEL = 15.2f
        const val SUPER_JUMP_VEL = 21.8f
        const val FAST_FALL_VEL = -29.0f
        const val ROLL_DURATION = 0.68f
        const val BASE_SPEED = 17.5f
        const val MAX_SPEED = 36.0f
    }

    var state = GameState.TITLE
    var time = 0f
    var runTime = 0f
    var distance = 0f
    var score = 0
    var runCoins = 0
    var speed = BASE_SPEED
    var scrollOffset = 0f
    var newBestPlayed = false
    var gameOverReason = "BUSTED!"
    var countdownTimer = 0f

    // Player physics
    var lane = 1
    var prevLane = 1
    var playerX = 0f
    var playerY = 0f
    var playerVelY = 0f
    var playerGroundY = 0f
    var onGround = true
    var coyoteTimer = 0f
    var jumpBuffer = 0f
    var rollTimer = 0f
    var stumbleTimer = 0f
    var guardCloseTimer = 0f
    var invulnTimer = 0f
    var hitstopTimer = 0f
    var shakeAmt = 0f
    var hurtFlash = 0f
    var laneBank = 0f
    var runPhase = 0f
    var landSquash = 0f
    var crashFallProgress = 0f
    var lastTapWasHoverboardHint = false

    // Power-ups & hoverboard
    var hoverboardTimer = 0f
    var magnetTimer = 0f
    var magnetMax = 10f
    var jetpackTimer = 0f
    var jetpackMax = 8f
    var sneakersTimer = 0f
    var sneakersMax = 10f
    var multiplierTimer = 0f
    var multiplierMax = 10f

    // Guard / Dog chasing state
    var guardX = 0f
    var guardZ = 3.2f
    var guardDistTarget = 3.2f
    var dogX = 0.9f
    var dogZ = 3.0f

    // Dynamic world curve
    var curveX = 0f
    var curveY = 0.0021f

    // World objects
    val obstacles = ArrayList<Obstacle>(40)
    val pickups = ArrayList<Pickup>(160)
    val particles = Array(140) { Particle() }
    val popups = ArrayList<FloatingPopup>(8)
    private var nextParticle = 0
    private var nextSpawnZ = -34f
    private var patternIndex = 0
    private val rng = Random(System.currentTimeMillis())

    var vibrateCallback: (() -> Unit)? = null
    var hudDirty = true

    init {
        resetPreviewScene()
    }

    private fun resetPreviewScene() {
        obstacles.clear()
        pickups.clear()
        // Frame colorful background trains & coins on live title screen!
        obstacles.add(Obstacle(ObstacleKind.TRAIN, 0, -24f, TRAIN_LEN, TRAIN_HEIGHT, 0f, 0))
        obstacles.add(Obstacle(ObstacleKind.TRAIN, 2, -32f, TRAIN_LEN, TRAIN_HEIGHT, 0f, 1))
        obstacles.add(Obstacle(ObstacleKind.TRAIN_RAMP, 1, -46f, RAMP_LEN, TRAIN_HEIGHT, 0f, 2))
        obstacles.add(Obstacle(ObstacleKind.BARRIER_JUMP, 1, -18f, 0.8f, 0.95f, 0f, 0))
        for (i in 0..5) {
            pickups.add(Pickup(true, lane = 1, x = 0f, y = 0.9f, z = -9f - i * 2.2f, baseY = 0.9f))
        }
        playerX = 0f; playerY = 0f; lane = 1; prevLane = 1
        guardX = -1.45f; guardZ = -2.4f; dogX = 1.25f; dogZ = -2.0f
    }

    fun startNewRun() {
        sound.playClick()
        save.totalRuns += 1
        state = GameState.PLAYING
        runTime = 0f
        distance = 0f
        score = 0
        runCoins = 0
        speed = BASE_SPEED
        newBestPlayed = false
        gameOverReason = "BUSTED!"

        lane = 1; prevLane = 1
        playerX = 0f; playerY = 0f; playerVelY = 0f; playerGroundY = 0f
        onGround = true; coyoteTimer = 0f; jumpBuffer = 0f; rollTimer = 0f
        stumbleTimer = 0f; guardCloseTimer = 5.5f // Guard starts visible behind you chasing out of the station!
        invulnTimer = 0f; hitstopTimer = 0f; shakeAmt = 0f; hurtFlash = 0f
        laneBank = 0f; runPhase = 0f; landSquash = 0f; crashFallProgress = 0f

        hoverboardTimer = 0f; magnetTimer = 0f; jetpackTimer = 0f
        sneakersTimer = 0f; multiplierTimer = 0f

        guardX = 0f; guardZ = 3.3f; dogX = 0.95f; dogZ = 3.0f
        obstacles.clear(); pickups.clear()
        synchronized(popups) { popups.clear() }
        for (p in particles) p.alive = false

        nextSpawnZ = -34f
        // Friendly opening coin trail right ahead!
        spawnCoinLine(1, -12f, 6, 2.2f, 0.95f)
        while (nextSpawnZ > -145f) spawnNextPattern()

        sound.setMusicVolumeDuck(false)
        sound.startMusic()
        hudDirty = true
    }

    fun togglePause() {
        if (state == GameState.PLAYING) {
            sound.playClick()
            sound.setMusicVolumeDuck(true)
            state = GameState.PAUSED
            hudDirty = true
        } else if (state == GameState.PAUSED) {
            sound.playClick()
            state = GameState.COUNTDOWN
            countdownTimer = 2.1f
            hudDirty = true
        }
    }

    fun goHome() {
        sound.playClick()
        state = GameState.TITLE
        sound.setMusicVolumeDuck(true)
        resetPreviewScene()
        hudDirty = true
    }

    fun activeScoreMultiplier(): Int {
        val base = 1 + (save.getUpgradeLevel(SaveData.UPG_MULTIPLIER) - 1)
        return if (multiplierTimer > 0f) base * 2 else base
    }

    // ---- PLAYER CONTROLS ----
    fun swipeLeft() {
        if (state != GameState.PLAYING) return
        if (lane > 0) {
            prevLane = lane
            lane -= 1
            laneBank = -1.0f
            sound.playSwipe()
        } else {
            // Bumper graze on left station wall feels responsive!
            laneBank = -0.55f
            shakeAmt = max(shakeAmt, 0.08f)
        }
    }

    fun swipeRight() {
        if (state != GameState.PLAYING) return
        if (lane < 2) {
            prevLane = lane
            lane += 1
            laneBank = 1.0f
            sound.playSwipe()
        } else {
            laneBank = 0.55f
            shakeAmt = max(shakeAmt, 0.08f)
        }
    }

    fun swipeUp() {
        if (state != GameState.PLAYING) return
        if (jetpackTimer > 0f) return
        jumpBuffer = 0.15f
        rollTimer = 0f
    }

    fun swipeDown() {
        if (state != GameState.PLAYING) return
        if (jetpackTimer > 0f) return
        if (!onGround) {
            playerVelY = FAST_FALL_VEL
            rollTimer = ROLL_DURATION * 0.85f
            sound.playRoll()
            spawnBurst(playerX, playerY + 0.5f, 0f, 6, 0.95f, 0.92f, 0.85f, additive = false, spd = 3.2f)
        } else {
            rollTimer = ROLL_DURATION
            landSquash = 0.28f
            sound.playRoll()
            spawnBurst(playerX, playerY + 0.12f, 0.35f, 7, 0.90f, 0.86f, 0.78f, additive = false, spd = 2.6f)
        }
    }

    fun activateHoverboard(): Boolean {
        if (state != GameState.PLAYING) return false
        if (hoverboardTimer > 0f) return false
        if (save.hoverboards <= 0) {
            addPopup("NO BOARDS!", 0xFFFF7A59.toInt())
            return false
        }
        save.hoverboards -= 1
        hoverboardTimer = 30.0f
        sound.playBoardOn()
        addPopup("HOVERBOARD!", 0xFF00F0FF.toInt())
        spawnBurst(playerX, playerY + 0.3f, 0f, 18, 0.0f, 0.95f, 1.0f, additive = true, spd = 6.5f)
        hudDirty = true
        return true
    }

    // ---- FIXED/CLAMPED UPDATE ----
    fun update(rawDt: Float) {
        val dt = rawDt.coerceIn(0f, 0.05f)
        time += dt

        // Update popups & particles always when not paused
        if (state != GameState.PAUSED) {
            updateParticles(dt)
            synchronized(popups) {
                var i = popups.size - 1
                while (i >= 0) {
                    popups[i].age += dt
                    if (popups[i].age >= popups[i].life) popups.removeAt(i)
                    i--
                }
            }
        }

        when (state) {
            GameState.TITLE -> {
                scrollOffset += dt * 4.2f
                runPhase += dt * 2.4f
                curveX = sin(time * 0.22f) * 0.0005f
                return
            }
            GameState.PAUSED -> return
            GameState.COUNTDOWN -> {
                countdownTimer -= dt
                if (countdownTimer <= 0f) {
                    state = GameState.PLAYING
                    sound.setMusicVolumeDuck(false)
                    hudDirty = true
                }
                return
            }
            GameState.GAMEOVER -> {
                crashFallProgress = min(1f, crashFallProgress + dt * 3.0f)
                shakeAmt = max(0f, shakeAmt - dt * 2.4f)
                hurtFlash = max(0f, hurtFlash - dt * 2.2f)
                guardX = Math3D.lerp(guardX, playerX - 0.15f, min(1f, dt * 7f))
                guardZ = Math3D.lerp(guardZ, 1.45f, min(1f, dt * 7f))
                dogX = Math3D.lerp(dogX, playerX + 0.85f, min(1f, dt * 7f))
                dogZ = Math3D.lerp(dogZ, 1.25f, min(1f, dt * 7f))
                return
            }
            GameState.PLAYING -> {}
        }

        if (hitstopTimer > 0f) {
            hitstopTimer -= dt
            shakeAmt = max(0f, shakeAmt - dt * 1.4f)
            return
        }

        runTime += dt
        // Smooth Subway Surfers speed curve!
        speed = Math3D.clamp(BASE_SPEED + runTime * 0.28f + (distance / 450f) * 1.4f, BASE_SPEED, MAX_SPEED)
        val effectiveSpeed = if (jetpackTimer > 0f) speed * 1.32f else speed

        distance += effectiveSpeed * dt
        scrollOffset += effectiveSpeed * dt
        val mult = activeScoreMultiplier()
        val prevScore = score
        score = (distance * mult * 1.1f).toInt() + runCoins * 2
        if (score > save.bestScore && save.bestScore > 0 && !newBestPlayed) {
            newBestPlayed = true
            sound.playNewBest()
            addPopup("NEW BEST!", 0xFFFFE042.toInt())
        }
        if (score != prevScore) hudDirty = true

        // Gentle scenic Subway Surfers curved horizon sway
        curveX = sin(runTime * 0.13f) * 0.0014f

        // Decrement timers
        if (stumbleTimer > 0f) stumbleTimer = max(0f, stumbleTimer - dt)
        if (guardCloseTimer > 0f) guardCloseTimer = max(0f, guardCloseTimer - dt)
        if (invulnTimer > 0f) invulnTimer = max(0f, invulnTimer - dt)
        if (rollTimer > 0f) rollTimer = max(0f, rollTimer - dt)
        if (hoverboardTimer > 0f) {
            hoverboardTimer = max(0f, hoverboardTimer - dt)
            if (rng.nextFloat() < 0.55f) {
                spawnParticle(
                    playerX + (rng.nextFloat() - 0.5f) * 0.45f,
                    playerY + 0.08f,
                    0.55f,
                    (rng.nextFloat() - 0.5f) * 1.2f,
                    0.3f + rng.nextFloat() * 0.6f,
                    effectiveSpeed * 0.25f,
                    0.26f, 0.24f, 0.0f, 0.95f, 1.0f, true, 0f
                )
            }
        }
        if (magnetTimer > 0f) magnetTimer = max(0f, magnetTimer - dt)
        if (sneakersTimer > 0f) sneakersTimer = max(0f, sneakersTimer - dt)
        if (multiplierTimer > 0f) multiplierTimer = max(0f, multiplierTimer - dt)
        if (jetpackTimer > 0f) {
            jetpackTimer = max(0f, jetpackTimer - dt)
            // Twin fiery exhaust particles!
            for (sx in floatArrayOf(-0.22f, 0.22f)) {
                spawnParticle(
                    playerX + sx, playerY + 0.55f, 0.42f,
                    (rng.nextFloat() - 0.5f) * 1.0f,
                    -2.5f - rng.nextFloat() * 2.0f,
                    4.5f,
                    0.28f, 0.34f, 1.0f, rng.nextFloat() * 0.65f + 0.35f, 0.1f, true, 0f
                )
            }
        }

        shakeAmt = max(0f, shakeAmt - dt * 2.8f)
        hurtFlash = max(0f, hurtFlash - dt * 2.5f)
        landSquash = max(0f, landSquash - dt * 2.2f)
        laneBank = Math3D.lerp(laneBank, 0f, min(1f, dt * 10f))

        // Player X lane spring
        val targetX = LANE_X[lane]
        playerX = Math3D.lerp(playerX, targetX, min(1f, dt * 16.5f))

        // Calculate ground surface beneath player (ground y=0, train roof y=2.95, or ramp slope!)
        val supportY = computeSupportHeight(playerX, playerY)
        playerGroundY = supportY

        if (jetpackTimer > 0f) {
            val flyY = 6.2f + sin(runTime * 4.5f) * 0.28f
            playerY = Math3D.lerp(playerY, flyY, min(1f, dt * 6.5f))
            playerVelY = 0f
            onGround = false
            rollTimer = 0f
            invulnTimer = max(invulnTimer, 0.25f) // safe descent grace!
        } else {
            if (onGround) {
                if (playerY > supportY + 0.38f) {
                    // Walked off edge of a train roof!
                    onGround = false
                    coyoteTimer = 0.09f
                } else {
                    playerY = Math3D.lerp(playerY, supportY, min(1f, dt * 28f))
                    playerVelY = 0f
                    coyoteTimer = 0.09f
                }
            } else {
                coyoteTimer = max(0f, coyoteTimer - dt)
            }

            // Input buffered jump
            if (jumpBuffer > 0f) {
                jumpBuffer = max(0f, jumpBuffer - dt)
                if (onGround || coyoteTimer > 0f) {
                    val v = if (sneakersTimer > 0f) SUPER_JUMP_VEL else JUMP_VEL
                    playerVelY = v
                    onGround = false
                    coyoteTimer = 0f
                    jumpBuffer = 0f
                    sound.playJump()
                    spawnBurst(playerX, playerY + 0.1f, 0.15f, 8, 0.94f, 0.90f, 0.82f, false, 2.8f)
                }
            }

            if (!onGround) {
                playerVelY -= GRAVITY * dt
                val nextY = playerY + playerVelY * dt
                if (playerVelY <= 0f && nextY <= supportY && playerY >= supportY - 0.55f) {
                    playerY = supportY
                    playerVelY = 0f
                    onGround = true
                    landSquash = 0.34f
                    sound.playLand()
                    spawnBurst(playerX, playerY + 0.08f, 0.2f, 6, 0.92f, 0.88f, 0.78f, false, 2.4f)
                } else {
                    playerY = nextY
                }
            }
            if (playerY < supportY && playerY >= supportY - 0.45f) {
                playerY = supportY
                playerVelY = 0f
                onGround = true
            }
        }

        // Running stride animation cadence scales smoothly with speed
        runPhase += dt * (effectiveSpeed * 0.62f)

        // Inspector & Dog chasing smoothly!
        guardDistTarget = if (guardCloseTimer > 0f) 2.55f else 8.8f
        guardZ = Math3D.lerp(guardZ, guardDistTarget, min(1f, dt * 3.8f))
        guardX = Math3D.lerp(guardX, playerX * 0.92f, min(1f, dt * 6.5f))
        dogZ = guardZ - 0.35f
        dogX = Math3D.lerp(dogX, guardX + 0.92f, min(1f, dt * 7.5f))

        // Move obstacles & check collisions
        val playerHalfW = 0.34f
        val playerH = if (rollTimer > 0f) 0.76f else 1.70f

        var oi = obstacles.size - 1
        while (oi >= 0) {
            val o = obstacles[oi]
            o.z += (effectiveSpeed + o.movingSpeed) * dt

            // Express train horn telegraph!
            if (o.movingSpeed > 0f && !o.hornPlayed && o.z > -62f && o.z < -20f) {
                o.hornPlayed = true
                if (jetpackTimer <= 0f) sound.playHorn()
            }

            if (o.alive && jetpackTimer <= 0f) {
                checkObstacleCollision(o, playerHalfW, playerH)
            }

            if (o.z > 22f || !o.alive) {
                obstacles.removeAt(oi)
            }
            oi--
        }

        // Move pickups & collect
        val magnetActive = magnetTimer > 0f
        var pi = pickups.size - 1
        while (pi >= 0) {
            val p = pickups[pi]
            p.z += effectiveSpeed * dt

            if (p.isCoin && magnetActive && !p.collected) {
                val distSq = (p.x - playerX) * (p.x - playerX) + (p.y - (playerY + 0.95f)) * (p.y - (playerY + 0.95f)) + p.z * p.z
                if (distSq < 18f * 18f) {
                    p.magnetPull = true
                }
            }

            if (p.magnetPull && !p.collected) {
                val k = min(1f, dt * 13.5f)
                p.x = Math3D.lerp(p.x, playerX, k)
                p.y = Math3D.lerp(p.y, playerY + 0.95f, k)
                p.z = Math3D.lerp(p.z, 0f, k)
            } else {
                p.y = p.baseY + sin(time * 4.2f + p.z * 0.4f) * 0.14f
            }

            if (!p.collected) {
                val dx = abs(p.x - playerX)
                val dy = abs(p.y - (playerY + 0.85f))
                val dz = abs(p.z)
                val radX = if (p.isCoin) 0.95f else 1.05f
                val radY = if (p.isCoin) 1.25f else 1.40f
                val radZ = 1.15f
                if (dx < radX && dy < radY && dz < radZ) {
                    p.collected = true
                    if (p.isCoin) {
                        val value = if (multiplierTimer > 0f) 2 else 1
                        runCoins += value
                        save.coins += value
                        sound.playCoin()
                        spawnBurst(p.x, p.y, p.z, 6, 1.0f, 0.88f, 0.22f, true, 4.2f)
                    } else {
                        collectPowerup(p.powerType)
                    }
                    hudDirty = true
                }
            }

            if (p.collected || p.z > 12f) pickups.removeAt(pi)
            pi--
        }

        // Spawn ahead continuously
        nextSpawnZ += effectiveSpeed * dt
        while (nextSpawnZ > -150f) {
            spawnNextPattern()
        }
    }

    private fun computeSupportHeight(px: Float, py: Float): Float {
        var maxH = 0f
        for (o in obstacles) {
            if (!o.alive) continue
            if (o.kind != ObstacleKind.TRAIN && o.kind != ObstacleKind.TRAIN_RAMP) continue
            val ox = LANE_X[o.lane]
            if (abs(px - ox) > 1.18f) continue
            val halfL = o.length * 0.5f
            val localZ = -o.z // playerZ = 0 -> relative coordinate inside train [-halfL, +halfL]
            if (localZ < -halfL - 0.1f || localZ > halfL + 0.1f) continue

            if (o.kind == ObstacleKind.TRAIN_RAMP && localZ >= 1.0f) {
                // Smooth wedge ramp from localZ=+6.0 (y=0) to localZ=+1.0 (y=2.95)!
                val t = Math3D.clamp((6.0f - localZ) / RAMP_SLOPE_LEN, 0f, 1f)
                val rh = t * TRAIN_HEIGHT
                if (py >= rh - 0.9f) maxH = max(maxH, rh)
            } else {
                // Flat train roof: only stand on it if already above ~80% of roof height!
                if (py >= TRAIN_HEIGHT - 0.72f) maxH = max(maxH, TRAIN_HEIGHT)
            }
        }
        return maxH
    }

    private fun checkObstacleCollision(o: Obstacle, pHalfW: Float, pH: Float) {
        val ox = LANE_X[o.lane]
        val halfW = if (o.kind == ObstacleKind.TRAIN || o.kind == ObstacleKind.TRAIN_RAMP) 1.00f else 1.02f
        val halfL = o.length * 0.5f
        val dx = abs(playerX - ox)
        if (dx > halfW + pHalfW) return

        // Z overlap check (player sits around z=0, radius ~0.35m)
        val frontZ = o.z + halfL   // closest face to camera
        val backZ = o.z - halfL    // far face
        if (frontZ < -0.35f || backZ > 0.35f) return

        when (o.kind) {
            ObstacleKind.TRAIN_RAMP -> {
                val localZ = -o.z
                if (localZ >= 0.85f) {
                    // Always climbable ramp slope!
                    return
                }
                if (playerY >= TRAIN_HEIGHT - 0.72f) return
                handleFatalOrStumble(o, ox, true)
            }
            ObstacleKind.TRAIN -> {
                if (playerY >= TRAIN_HEIGHT - 0.72f) return
                // Side graze vs head-on!
                val wasDifferentLane = prevLane != o.lane
                val deepInsideX = dx < halfW - 0.14f
                val frontHit = frontZ > -0.35f && frontZ < 2.2f && backZ < -0.2f
                if (!deepInsideX && wasDifferentLane && !frontHit) {
                    triggerStumble(o.lane)
                } else if (backZ <= 0.3f && backZ > -2.4f && !deepInsideX) {
                    // Player slipped onto train side edge near rear
                    triggerStumble(o.lane)
                } else {
                    handleFatalOrStumble(o, ox, dx < 0.75f || frontZ < 1.6f)
                }
            }
            ObstacleKind.BARRIER_JUMP -> {
                if (playerY >= o.height - 0.18f) return
                handleFatalOrStumble(o, ox, true)
            }
            ObstacleKind.BARRIER_ROLL -> {
                // Overhead sign bottom is at y = 1.28f; rolling player height is 0.76f!
                if (rollTimer > 0f || pH <= 0.9f || playerY >= 2.38f) return
                handleFatalOrStumble(o, ox, true)
            }
            ObstacleKind.BARRIER_FULL -> {
                if (playerY >= 2.25f) return
                handleFatalOrStumble(o, ox, true)
            }
        }
    }

    private fun triggerStumble(obsLane: Int) {
        if (invulnTimer > 0f) return
        if (stumbleTimer > 0f) {
            // Double stumble -> CAUGHT!
            triggerGameOver("CAUGHT!")
            return
        }
        // Bounce back cleanly to previous lane!
        if (prevLane != obsLane) {
            lane = prevLane
        } else {
            lane = if (obsLane == 0) 1 else if (obsLane == 2) 1 else 0
        }
        stumbleTimer = 6.5f
        guardCloseTimer = 7.0f
        invulnTimer = 0.55f
        shakeAmt = 0.55f
        hurtFlash = 0.65f
        sound.playStumble()
        vibrateCallback?.invoke()
        addPopup("STUMBLE!", 0xFFFF9F1C.toInt())
        spawnBurst(playerX, playerY + 1.0f, 0f, 12, 1.0f, 0.7f, 0.2f, true, 4.5f)
    }

    private fun handleFatalOrStumble(o: Obstacle, ox: Float, isFatal: Boolean) {
        if (invulnTimer > 0f) return
        if (hoverboardTimer > 0f) {
            // HOVERBOARD RESCUE SHOCKWAVE!!
            hoverboardTimer = 0f
            invulnTimer = 1.6f
            hitstopTimer = 0.09f
            shakeAmt = 0.95f
            sound.playBoardBreak()
            vibrateCallback?.invoke()
            addPopup("SAVED!", 0xFF00F0FF.toInt())
            // Clear nearby obstacles so player breathes cleanly!
            for (other in obstacles) {
                if (abs(other.z) < 22f) {
                    other.alive = false
                    spawnBurst(LANE_X[other.lane], 1.4f, other.z, 10, 0.1f, 0.92f, 1.0f, true, 6.5f)
                }
            }
            spawnBurst(playerX, playerY + 1.0f, 0f, 24, 0.0f, 0.95f, 1.0f, true, 8.5f)
            hudDirty = true
            return
        }
        if (!isFatal) {
            triggerStumble(o.lane)
            return
        }
        // Slight edge forgiveness on static barriers
        if (abs(playerX - ox) > 0.92f && (o.kind == ObstacleKind.BARRIER_JUMP || o.kind == ObstacleKind.BARRIER_FULL)) {
            triggerStumble(o.lane)
            return
        }
        triggerGameOver("WIPEOUT!")
    }

    private fun triggerGameOver(reason: String) {
        state = GameState.GAMEOVER
        gameOverReason = reason
        crashFallProgress = 0f
        shakeAmt = 1.0f
        hurtFlash = 0.9f
        sound.playCrash()
        sound.setMusicVolumeDuck(true)
        vibrateCallback?.invoke()
        spawnBurst(playerX, playerY + 1.1f, 0f, 26, 1.0f, 0.45f, 0.18f, true, 7.5f)
        if (score > save.bestScore) {
            save.bestScore = score
            newBestPlayed = true
        }
        hudDirty = true
    }

    private fun collectPowerup(type: PowerType) {
        sound.playPowerup()
        spawnBurst(playerX, playerY + 1.0f, 0f, 18, 1.0f, 0.95f, 0.4f, true, 6.0f)
        when (type) {
            PowerType.MAGNET -> {
                magnetMax = save.upgradeDuration(SaveData.UPG_MAGNET, 10f)
                magnetTimer = magnetMax
                addPopup("COIN MAGNET!", 0xFFFF4D6D.toInt())
            }
            PowerType.JETPACK -> {
                jetpackMax = save.upgradeDuration(SaveData.UPG_JETPACK, 8f)
                jetpackTimer = jetpackMax
                // Spawn rich airborne 3-lane bonus coin skyway!
                val len = (jetpackMax * speed * 1.15f).toInt()
                val rows = max(12, len / 3)
                for (i in 0 until rows) {
                    val cz = -16f - i * 3.0f
                    val ln = (i / 4) % 3
                    pickups.add(Pickup(true, lane = ln, x = LANE_X[ln], y = 6.2f, z = cz, baseY = 6.2f))
                }
                addPopup("JETPACK!", 0xFF00E5FF.toInt())
            }
            PowerType.SNEAKERS -> {
                sneakersMax = save.upgradeDuration(SaveData.UPG_SNEAKERS, 10f)
                sneakersTimer = sneakersMax
                addPopup("SUPER JUMP!", 0xFF52FF4D.toInt())
            }
            PowerType.MULTIPLIER -> {
                multiplierMax = save.upgradeDuration(SaveData.UPG_MULTIPLIER, 10f)
                multiplierTimer = multiplierMax
                addPopup("2X SCORE!", 0xFFFFE042.toInt())
            }
        }
    }

    // ---- FAIR PROCEDURAL CHUNK PATTERNS ----
    private fun spawnNextPattern() {
        val z0 = nextSpawnZ
        val diff = Math3D.clamp(distance / 900f, 0f, 1f)
        val p = if (patternIndex < 3) patternIndex else rng.nextInt(10)
        patternIndex++

        when (p) {
            0 -> {
                // Classic Jump Hurdle + Coin Arc + side parked train
                val ln = rng.nextInt(3)
                val tLane = (ln + 1 + rng.nextInt(2)) % 3
                obstacles.add(Obstacle(ObstacleKind.BARRIER_JUMP, ln, z0, 0.75f, 0.95f, 0f, 0))
                spawnCoinArc(ln, z0 + 3.5f, z0 - 3.5f, 5, 2.3f)
                obstacles.add(Obstacle(ObstacleKind.TRAIN, tLane, z0 - 4f, TRAIN_LEN, TRAIN_HEIGHT, 0f, rng.nextInt(4)))
                spawnCoinLine((3 - ln - tLane).coerceIn(0, 2), z0 - 2f, 5, 2.2f, 0.95f)
                nextSpawnZ -= 24f
            }
            1 -> {
                // High Overhead Roll Sign + Coin Line Underneath!
                val ln = rng.nextInt(3)
                obstacles.add(Obstacle(ObstacleKind.BARRIER_ROLL, ln, z0, 0.7f, 2.55f, 0f, 0))
                spawnCoinLine(ln, z0 + 3.5f, 6, 1.8f, 0.52f)
                val side = (ln + 1) % 3
                obstacles.add(Obstacle(ObstacleKind.BARRIER_FULL, side, z0 - 6f, 0.8f, 2.3f, 0f, 0))
                nextSpawnZ -= 23f
            }
            2 -> {
                // Climbable Ramp Train -> Bonus Roof Coin Highway!!
                val ln = rng.nextInt(3)
                obstacles.add(Obstacle(ObstacleKind.TRAIN_RAMP, ln, z0, RAMP_LEN, TRAIN_HEIGHT, 0f, rng.nextInt(4)))
                obstacles.add(Obstacle(ObstacleKind.TRAIN, ln, z0 - 12.6f, TRAIN_LEN, TRAIN_HEIGHT, 0f, rng.nextInt(4)))
                obstacles.add(Obstacle(ObstacleKind.TRAIN, ln, z0 - 25.2f, TRAIN_LEN, TRAIN_HEIGHT, 0f, rng.nextInt(4)))
                // Ramp climbing coins -> flat roof coins!
                for (i in 0..4) {
                    val t = i / 4f
                    pickups.add(Pickup(true, lane = ln, x = LANE_X[ln], y = 0.9f + t * TRAIN_HEIGHT, z = z0 + 5.2f - t * 4.5f, baseY = 0.9f + t * TRAIN_HEIGHT))
                }
                spawnCoinLine(ln, z0 - 2f, 11, 2.4f, TRAIN_HEIGHT + 0.95f)
                // Optional powerup hovering on roof!
                if (rng.nextFloat() < 0.75f) maybeSpawnPowerup(ln, z0 - 16f, TRAIN_HEIGHT + 1.15f)
                // Flank trains for rich yard density (always leave at least one ground exit!)
                val flank = (ln + 1) % 3
                obstacles.add(Obstacle(ObstacleKind.TRAIN, flank, z0 - 8f, TRAIN_LEN, TRAIN_HEIGHT, 0f, rng.nextInt(4)))
                nextSpawnZ -= 38f
            }
            3 -> {
                // Express Oncoming Train with Horn Telegraph!
                val exLane = rng.nextInt(3)
                val safeLane = (exLane + 1 + rng.nextInt(2)) % 3
                val exSpd = 12f + diff * 10f
                obstacles.add(Obstacle(ObstacleKind.TRAIN, exLane, z0 - 18f, TRAIN_LEN, TRAIN_HEIGHT, exSpd, 1))
                spawnCoinLine(safeLane, z0 + 2f, 7, 2.3f, 0.95f)
                obstacles.add(Obstacle(ObstacleKind.BARRIER_JUMP, safeLane, z0 - 6f, 0.75f, 0.95f, 0f, 0))
                if (rng.nextFloat() < 0.45f) maybeSpawnPowerup(safeLane, z0 - 14f, 1.15f)
                nextSpawnZ -= 29f
            }
            4 -> {
                // Staggered Yard Slalom (left -> center -> right rhythm!)
                obstacles.add(Obstacle(ObstacleKind.TRAIN, 0, z0, TRAIN_LEN, TRAIN_HEIGHT, 0f, 0))
                obstacles.add(Obstacle(ObstacleKind.TRAIN, 2, z0 - 10f, TRAIN_LEN, TRAIN_HEIGHT, 0f, 2))
                obstacles.add(Obstacle(ObstacleKind.BARRIER_JUMP, 1, z0 - 4f, 0.75f, 0.95f, 0f, 0))
                obstacles.add(Obstacle(ObstacleKind.BARRIER_ROLL, 1, z0 - 15f, 0.7f, 2.55f, 0f, 0))
                spawnCoinLine(1, z0 + 2f, 8, 2.3f, 0.95f)
                nextSpawnZ -= 28f
            }
            5 -> {
                // Twin Blockers + Open Lane Powerup Reward!
                val open = rng.nextInt(3)
                for (l in 0..2) {
                    if (l != open) {
                        obstacles.add(Obstacle(ObstacleKind.BARRIER_FULL, l, z0, 0.8f, 2.3f, 0f, 0))
                    }
                }
                spawnCoinLine(open, z0 + 4f, 6, 2.0f, 0.95f)
                if (rng.nextFloat() < 0.5f) maybeSpawnPowerup(open, z0 - 10f, 1.15f)
                nextSpawnZ -= 20f
            }
            6 -> {
                // Double Ramp Train Choice!
                val rLane = if (rng.nextBoolean()) 0 else 2
                val midTrain = 1
                obstacles.add(Obstacle(ObstacleKind.TRAIN_RAMP, rLane, z0, RAMP_LEN, TRAIN_HEIGHT, 0f, 3))
                obstacles.add(Obstacle(ObstacleKind.TRAIN, midTrain, z0 - 4f, TRAIN_LEN, TRAIN_HEIGHT, 0f, 0))
                spawnCoinLine(rLane, z0 - 4f, 6, 2.2f, TRAIN_HEIGHT + 0.95f)
                spawnCoinLine(2 - rLane, z0 + 2f, 6, 2.3f, 0.95f)
                nextSpawnZ -= 28f
            }
            7 -> {
                // Jump -> Roll Rapid Rhythm!
                val ln = rng.nextInt(3)
                obstacles.add(Obstacle(ObstacleKind.BARRIER_JUMP, ln, z0, 0.75f, 0.95f, 0f, 0))
                obstacles.add(Obstacle(ObstacleKind.BARRIER_ROLL, ln, z0 - 10.5f, 0.7f, 2.55f, 0f, 0))
                spawnCoinArc(ln, z0 + 3.0f, z0 - 3.0f, 5, 2.2f)
                spawnCoinLine(ln, z0 - 7.5f, 4, 1.8f, 0.52f)
                nextSpawnZ -= 22f
            }
            8 -> {
                // Parallel Express Rush (1 lane always completely clear!)
                val safe = rng.nextInt(3)
                val other1 = (safe + 1) % 3
                val other2 = (safe + 2) % 3
                obstacles.add(Obstacle(ObstacleKind.TRAIN, other1, z0 - 10f, TRAIN_LEN, TRAIN_HEIGHT, 0f, 2))
                obstacles.add(Obstacle(ObstacleKind.TRAIN, other2, z0 - 22f, TRAIN_LEN, TRAIN_HEIGHT, 10f + diff * 9f, 1))
                spawnCoinLine(safe, z0 + 2f, 8, 2.4f, 0.95f)
                if (rng.nextFloat() < 0.45f) maybeSpawnPowerup(safe, z0 - 12f, 1.15f)
                nextSpawnZ -= 30f
            }
            else -> {
                // Triple Coin Festival Straightaway + low hurdle!
                for (l in 0..2) {
                    spawnCoinLine(l, z0, 5, 2.4f, 0.95f)
                }
                obstacles.add(Obstacle(ObstacleKind.BARRIER_JUMP, rng.nextInt(3), z0 - 14f, 0.75f, 0.95f, 0f, 0))
                nextSpawnZ -= 24f
            }
        }
    }

    private fun spawnCoinLine(laneIdx: Int, startZ: Float, count: Int, spacing: Float, y: Float) {
        val x = LANE_X[laneIdx]
        for (i in 0 until count) {
            val cz = startZ - i * spacing
            pickups.add(Pickup(true, lane = laneIdx, x = x, y = y, z = cz, baseY = y))
        }
    }

    private fun spawnCoinArc(laneIdx: Int, zStart: Float, zEnd: Float, count: Int, peakY: Float) {
        val x = LANE_X[laneIdx]
        for (i in 0 until count) {
            val t = if (count == 1) 0.5f else i.toFloat() / (count - 1)
            val cz = Math3D.lerp(zStart, zEnd, t)
            val cy = 0.95f + sin(t * Math.PI).toFloat() * peakY
            pickups.add(Pickup(true, lane = laneIdx, x = x, y = cy, z = cz, baseY = cy))
        }
    }

    private fun maybeSpawnPowerup(laneIdx: Int, z: Float, y: Float) {
        val all = PowerType.values()
        val chosen = all[rng.nextInt(all.size)]
        pickups.add(Pickup(false, chosen, laneIdx, LANE_X[laneIdx], y, z, y))
    }

    private fun addPopup(text: String, color: Int) {
        synchronized(popups) {
            if (popups.size >= 4) popups.removeAt(0)
            popups.add(FloatingPopup(text, color))
        }
    }

    private fun spawnBurst(x: Float, y: Float, z: Float, count: Int, r: Float, g: Float, b: Float, additive: Boolean, spd: Float) {
        for (i in 0 until count) {
            val ang = rng.nextFloat() * 6.28318f
            val elev = (rng.nextFloat() - 0.15f) * 1.4f
            val sp = spd * (0.45f + rng.nextFloat() * 0.75f)
            spawnParticle(
                x, y, z,
                Math3D.cosf(ang) * sp,
                elev * sp + 1.2f,
                Math3D.sinf(ang) * sp,
                0.28f + rng.nextFloat() * 0.24f,
                0.30f + rng.nextFloat() * 0.28f,
                r, g, b, additive, if (additive) -3.5f else -7.0f
            )
        }
    }

    private fun spawnParticle(
        x: Float, y: Float, z: Float,
        vx: Float, vy: Float, vz: Float,
        size: Float, life: Float,
        r: Float, g: Float, b: Float,
        additive: Boolean, gravity: Float
    ) {
        val p = particles[nextParticle]
        nextParticle = (nextParticle + 1) % particles.size
        p.alive = true
        p.x = x; p.y = y; p.z = z
        p.vx = vx; p.vy = vy; p.vz = vz
        p.size = size; p.age = 0f; p.life = life
        p.r = r; p.g = g; p.b = b
        p.additive = additive; p.gravity = gravity
    }

    private fun updateParticles(dt: Float) {
        for (p in particles) {
            if (!p.alive) continue
            p.age += dt
            if (p.age >= p.life) {
                p.alive = false
                continue
            }
            p.vy += p.gravity * dt
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.z += p.vz * dt
        }
    }
}
