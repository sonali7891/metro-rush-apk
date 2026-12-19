package com.metrorush.game

import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class GameRenderer(
    private val context: Context,
    val world: GameWorld,
    private val hudCallback: () -> Unit
) : GLSurfaceView.Renderer {

    // Programs
    private var worldProg = 0
    private var skyProg = 0
    private var spriteProg = 0

    // Uniform locations (world)
    private var uWModel = 0; private var uWViewProj = 0; private var uWCurve = 0; private var uWCamPos = 0
    private var uWUvScale = 0; private var uWUvOffset = 0; private var uWTint = 0
    private var uWSunDir = 0; private var uWSunCol = 0; private var uWAmbSky = 0; private var uWAmbGnd = 0
    private var uWFogCol = 0; private var uWFogRange = 0
    private var uWRough = 0; private var uWMetal = 0; private var uWEmit = 0
    private var uWUseTex = 0; private var uWTex = 0

    // Uniform locations (sky)
    private var uSSkyTop = 0; private var uSSkyMid = 0; private var uSSkyHor = 0; private var uSSunGlow = 0; private var uSTime = 0

    // Uniform locations (sprite)
    private var uPModel = 0; private var uPViewProj = 0; private var uPCurve = 0; private var uPCamPos = 0
    private var uPTex = 0; private var uPColor = 0

    // Meshes
    private lateinit var runnerModel: ModelAsset
    private lateinit var guardModel: ModelAsset
    private lateinit var dogModel: ModelAsset
    private lateinit var trainModel: ModelAsset
    private lateinit var rampModel: ModelAsset
    private lateinit var barrierJump: ModelAsset
    private lateinit var barrierRoll: ModelAsset
    private lateinit var barrierFull: ModelAsset
    private lateinit var coinModel: ModelAsset
    private lateinit var boardModel: ModelAsset
    private lateinit var pwMagnet: ModelAsset
    private lateinit var pwJetpack: ModelAsset
    private lateinit var pwSneakers: ModelAsset
    private lateinit var pwMulti: ModelAsset
    private lateinit var gantryModel: ModelAsset
    private lateinit var treeModel: ModelAsset
    private lateinit var lampModel: ModelAsset
    private lateinit var pillarModel: ModelAsset

    private lateinit var trackPlane: MeshPart
    private lateinit var outerGroundPlane: MeshPart
    private lateinit var wallBox: MeshPart
    private lateinit var buildingBox: MeshPart
    private var skyQuad = 0
    private var shadowQuad = 0
    private var particleQuad = 0

    // Textures
    private var texTrack = 0
    private var texWall = 0
    private var texBuilding = 0
    private var texShadow = 0
    private var texGlow = 0

    // Matrices & scratch buffers (zero per-frame allocations!)
    private val projM = FloatArray(16)
    private val viewM = FloatArray(16)
    private val viewProjM = FloatArray(16)
    private val modelM = FloatArray(16)
    private val childM = FloatArray(16)
    private val tmpM = FloatArray(16)

    private var camX = 0f
    private var camY = 5.4f
    private var camZ = 9.2f
    private var lastFrameNs = 0L
    private var aspect = 0.45f
    private var widthPx = 1080
    private var heightPx = 2400

    // Vibrant train livery palette!
    private val trainColors = arrayOf(
        floatArrayOf(0.06f, 0.72f, 0.85f), // Express Cyan/Teal
        floatArrayOf(0.92f, 0.24f, 0.28f), // Crimson City Line
        floatArrayOf(0.98f, 0.76f, 0.14f), // Sunny Yellow Metro
        floatArrayOf(0.24f, 0.50f, 0.96f)  // Royal Cobalt Express
    )
    private val buildingTints = arrayOf(
        floatArrayOf(0.96f, 0.86f, 0.78f),
        floatArrayOf(0.76f, 0.88f, 0.98f),
        floatArrayOf(0.96f, 0.78f, 0.82f),
        floatArrayOf(0.84f, 0.94f, 0.84f),
        floatArrayOf(0.92f, 0.88f, 0.98f)
    )
    private val white = floatArrayOf(1f, 1f, 1f)
    private val tmpCol = FloatArray(3)
    private val skyTop = FloatArray(3)
    private val skyMid = FloatArray(3)
    private val skyHor = FloatArray(3)
    private val fogCol = FloatArray(3)
    private val sunCol = FloatArray(3)
    private val ambSky = FloatArray(3)
    private val ambGnd = FloatArray(3)

    // 3 Dynamic Daylight Moods (Morning -> Sunset -> Twilight!)
    private val moodSkyTop = arrayOf(
        floatArrayOf(0.11f, 0.48f, 0.94f),
        floatArrayOf(0.28f, 0.24f, 0.62f),
        floatArrayOf(0.06f, 0.12f, 0.34f)
    )
    private val moodSkyMid = arrayOf(
        floatArrayOf(0.36f, 0.76f, 0.99f),
        floatArrayOf(0.94f, 0.48f, 0.42f),
        floatArrayOf(0.18f, 0.30f, 0.58f)
    )
    private val moodSkyHor = arrayOf(
        floatArrayOf(0.88f, 0.95f, 1.00f),
        floatArrayOf(1.00f, 0.80f, 0.52f),
        floatArrayOf(0.46f, 0.42f, 0.72f)
    )
    private val moodSun = arrayOf(
        floatArrayOf(1.00f, 0.95f, 0.82f),
        floatArrayOf(1.00f, 0.72f, 0.48f),
        floatArrayOf(0.75f, 0.82f, 1.00f)
    )
    private val moodAmbSky = arrayOf(
        floatArrayOf(0.55f, 0.74f, 0.95f),
        floatArrayOf(0.72f, 0.52f, 0.65f),
        floatArrayOf(0.38f, 0.46f, 0.75f)
    )
    private val moodAmbGnd = arrayOf(
        floatArrayOf(0.42f, 0.38f, 0.34f),
        floatArrayOf(0.38f, 0.26f, 0.28f),
        floatArrayOf(0.20f, 0.20f, 0.30f)
    )

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)
        GLES30.glClearColor(0.36f, 0.76f, 0.99f, 1f)

        worldProg = ShaderLib.link(ShaderLib.WORLD_VERT, ShaderLib.WORLD_FRAG)
        uWModel = GLES30.glGetUniformLocation(worldProg, "uModel")
        uWViewProj = GLES30.glGetUniformLocation(worldProg, "uViewProj")
        uWCurve = GLES30.glGetUniformLocation(worldProg, "uCurve")
        uWCamPos = GLES30.glGetUniformLocation(worldProg, "uCamPos")
        uWUvScale = GLES30.glGetUniformLocation(worldProg, "uUvScale")
        uWUvOffset = GLES30.glGetUniformLocation(worldProg, "uUvOffset")
        uWTint = GLES30.glGetUniformLocation(worldProg, "uTint")
        uWSunDir = GLES30.glGetUniformLocation(worldProg, "uSunDir")
        uWSunCol = GLES30.glGetUniformLocation(worldProg, "uSunColor")
        uWAmbSky = GLES30.glGetUniformLocation(worldProg, "uAmbientSky")
        uWAmbGnd = GLES30.glGetUniformLocation(worldProg, "uAmbientGround")
        uWFogCol = GLES30.glGetUniformLocation(worldProg, "uFogColor")
        uWFogRange = GLES30.glGetUniformLocation(worldProg, "uFogRange")
        uWRough = GLES30.glGetUniformLocation(worldProg, "uRoughness")
        uWMetal = GLES30.glGetUniformLocation(worldProg, "uMetallic")
        uWEmit = GLES30.glGetUniformLocation(worldProg, "uEmission")
        uWUseTex = GLES30.glGetUniformLocation(worldProg, "uUseTex")
        uWTex = GLES30.glGetUniformLocation(worldProg, "uTex")

        skyProg = ShaderLib.link(ShaderLib.SKY_VERT, ShaderLib.SKY_FRAG)
        uSSkyTop = GLES30.glGetUniformLocation(skyProg, "uSkyTop")
        uSSkyMid = GLES30.glGetUniformLocation(skyProg, "uSkyMid")
        uSSkyHor = GLES30.glGetUniformLocation(skyProg, "uSkyHorizon")
        uSSunGlow = GLES30.glGetUniformLocation(skyProg, "uSunGlow")
        uSTime = GLES30.glGetUniformLocation(skyProg, "uTime")

        spriteProg = ShaderLib.link(ShaderLib.SPRITE_VERT, ShaderLib.SPRITE_FRAG)
        uPModel = GLES30.glGetUniformLocation(spriteProg, "uModel")
        uPViewProj = GLES30.glGetUniformLocation(spriteProg, "uViewProj")
        uPCurve = GLES30.glGetUniformLocation(spriteProg, "uCurve")
        uPCamPos = GLES30.glGetUniformLocation(spriteProg, "uCamPos")
        uPTex = GLES30.glGetUniformLocation(spriteProg, "uTex")
        uPColor = GLES30.glGetUniformLocation(spriteProg, "uColor")

        // Load Blender 5.2 custom 3D assets!
        runnerModel = MeshLoader.loadMbm(context, "models/runner.mbm")
        guardModel = MeshLoader.loadMbm(context, "models/guard.mbm")
        dogModel = MeshLoader.loadMbm(context, "models/dog.mbm")
        trainModel = MeshLoader.loadMbm(context, "models/train_car.mbm")
        rampModel = MeshLoader.loadMbm(context, "models/train_ramp.mbm")
        barrierJump = MeshLoader.loadMbm(context, "models/barrier_jump.mbm")
        barrierRoll = MeshLoader.loadMbm(context, "models/barrier_roll.mbm")
        barrierFull = MeshLoader.loadMbm(context, "models/barrier_full.mbm")
        coinModel = MeshLoader.loadMbm(context, "models/coin.mbm")
        boardModel = MeshLoader.loadMbm(context, "models/hoverboard.mbm")
        pwMagnet = MeshLoader.loadMbm(context, "models/pw_magnet.mbm")
        pwJetpack = MeshLoader.loadMbm(context, "models/pw_jetpack.mbm")
        pwSneakers = MeshLoader.loadMbm(context, "models/pw_sneakers.mbm")
        pwMulti = MeshLoader.loadMbm(context, "models/pw_multiplier.mbm")
        gantryModel = MeshLoader.loadMbm(context, "models/gantry.mbm")
        treeModel = MeshLoader.loadMbm(context, "models/tree.mbm")
        lampModel = MeshLoader.loadMbm(context, "models/lamp_post.mbm")
        pillarModel = MeshLoader.loadMbm(context, "models/arch_pillar.mbm")

        // Subdivided track & ground strips smoothly curve with the horizon!
        // width=8.0 aligns texture lane centers (0.20, 0.50, 0.80) EXACTLY to -2.4, 0.0, +2.4!
        trackPlane = MeshLoader.createSubdividedPlane(8.0f, 168f, 4, 42, 1f, 22f)
        outerGroundPlane = MeshLoader.createSubdividedPlane(44f, 168f, 4, 28, 1f, 1f, 0.36f, 0.68f, 0.34f)
        wallBox = MeshLoader.createTexturedBox(1.1f, 5.2f, 12.0f, 1.0f, 1.0f)
        buildingBox = MeshLoader.createTexturedBox(7.2f, 1.0f, 9.0f, 1.0f, 2.2f)
        skyQuad = MeshLoader.createSkyQuad()
        shadowQuad = MeshLoader.createSpriteQuad(true)
        particleQuad = MeshLoader.createSpriteQuad(false)

        texTrack = TextureLoader.loadTexture(context, "textures/track_bed.png", repeat = true)
        texWall = TextureLoader.loadTexture(context, "textures/station_wall.png", repeat = false)
        texBuilding = TextureLoader.loadTexture(context, "textures/building_windows.png", repeat = true)
        texShadow = TextureLoader.loadTexture(context, "textures/shadow_blob.png", repeat = false)
        texGlow = TextureLoader.loadTexture(context, "textures/glow_dot.png", repeat = false)

        lastFrameNs = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        widthPx = width
        heightPx = max(1, height)
        aspect = widthPx.toFloat() / heightPx.toFloat()
        GLES30.glViewport(0, 0, widthPx, heightPx)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastFrameNs) / 1e9f).coerceIn(0f, 0.05f)
        lastFrameNs = now

        world.update(dt)
        hudCallback()

        updateLightingMood()
        updateCamera(dt)

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        // 1. Sky Dome
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glUseProgram(skyProg)
        GLES30.glUniform3fv(uSSkyTop, 1, skyTop, 0)
        GLES30.glUniform3fv(uSSkyMid, 1, skyMid, 0)
        GLES30.glUniform3fv(uSSkyHor, 1, skyHor, 0)
        GLES30.glUniform3fv(uSSunGlow, 1, sunCol, 0)
        GLES30.glUniform1f(uSTime, world.time)
        GLES30.glBindVertexArray(skyQuad)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)

        // 2. World Pass
        GLES30.glUseProgram(worldProg)
        GLES30.glUniformMatrix4fv(uWViewProj, 1, false, viewProjM, 0)
        GLES30.glUniform2f(uWCurve, world.curveX, world.curveY)
        GLES30.glUniform3f(uWCamPos, camX, camY, camZ)
        GLES30.glUniform3f(uWSunDir, 0.42f, 0.78f, 0.46f)
        GLES30.glUniform3fv(uWSunCol, 1, sunCol, 0)
        GLES30.glUniform3fv(uWAmbSky, 1, ambSky, 0)
        GLES30.glUniform3fv(uWAmbGnd, 1, ambGnd, 0)
        GLES30.glUniform3fv(uWFogCol, 1, fogCol, 0)
        GLES30.glUniform2f(uWFogRange, 64f, 152f)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glUniform1i(uWTex, 0)

        // Scrolling 3-lane track bed
        Math3D.setTransform(modelM, 0f, 0f, -64f)
        drawTexturedPart(trackPlane, modelM, texTrack, white, 1f, 1f, 0f, -world.scrollOffset * (22f / 168f))

        // Side grassy park ground beyond station walls (overlaps cleanly under curb at ±4.0!)
        Math3D.setTransform(modelM, -26.0f, -0.05f, -64f)
        drawUntexturedPart(outerGroundPlane, modelM, white)
        Math3D.setTransform(modelM, 26.0f, -0.05f, -64f)
        drawUntexturedPart(outerGroundPlane, modelM, white)

        // Repeating station brick murals, arches, gantries, lamps, trees & city skyline!
        val segSpacing = 12f
        val scrollSeg = world.scrollOffset % segSpacing
        for (i in -1..10) {
            val z = 12f - i * segSpacing + scrollSeg
            if (z < -126f || z > 18f) continue

            // Station side walls (flush right against the concrete curb at ±4.0!)
            Math3D.setTransform(modelM, -4.55f, 0f, z)
            drawTexturedPart(wallBox, modelM, texWall, white, 1f, 1f, 0f, 0f)
            Math3D.setTransform(modelM, 4.55f, 0f, z)
            drawTexturedPart(wallBox, modelM, texWall, white, 1f, 1f, 0f, 0f)

            // Arched brick pillars between murals
            val pz = z + 6.0f
            Math3D.setTransform(modelM, -4.35f, 0f, pz)
            drawModel(pillarModel, modelM)
            Math3D.setTransform(modelM, 4.35f, 0f, pz)
            drawModel(pillarModel, modelM)

            // Overhead gantries every 3 segments, raised clear above chase camera sightline!
            val idxAbs = ((world.scrollOffset / segSpacing).toInt() + i)
            if (idxAbs % 3 == 0 && z < -6f) {
                Math3D.setTransform(modelM, 0f, 0f, z, sy = 1.28f)
                drawModel(gantryModel, modelM)
            }

            // Trackside lamp posts
            Math3D.setTransform(modelM, -4.02f, 0f, z)
            drawModel(lampModel, modelM)
            Math3D.setTransform(modelM, 4.02f, 0f, z, ryDeg = 180f)
            drawModel(lampModel, modelM)

            // Stylized city skyline buildings & park trees beyond walls!
            val bSeed = abs((world.scrollOffset / segSpacing).toInt() - i)
            val bhL = 10f + ((bSeed * 7 + 3) % 5) * 4.2f
            val bhR = 11f + ((bSeed * 11 + 2) % 5) * 4.5f
            Math3D.setTransform(modelM, -11.4f, 0f, z, sy = bhL)
            drawTexturedPart(buildingBox, modelM, texBuilding, buildingTints[bSeed % buildingTints.size], 1f, 1f, 0f, 0f)
            Math3D.setTransform(modelM, 11.4f, 0f, z, sy = bhR)
            drawTexturedPart(buildingBox, modelM, texBuilding, buildingTints[(bSeed + 2) % buildingTints.size], 1f, 1f, 0f, 0f)

            if (idxAbs % 2 == 1) {
                Math3D.setTransform(modelM, -7.2f, 0f, pz)
                drawModel(treeModel, modelM)
                Math3D.setTransform(modelM, 7.2f, 0f, pz, ryDeg = 90f)
                drawModel(treeModel, modelM)
            }
        }

        // Obstacles (trains, ramp trains, barriers)
        for (o in world.obstacles) {
            if (!o.alive || o.z < -128f || o.z > 20f) continue
            val ox = GameWorld.LANE_X[o.lane]
            val livery = trainColors[o.colorIdx % trainColors.size]
            when (o.kind) {
                ObstacleKind.TRAIN -> {
                    Math3D.setTransform(modelM, ox, 0f, o.z)
                    drawModel(trainModel, modelM, paintTint = livery)
                }
                ObstacleKind.TRAIN_RAMP -> {
                    Math3D.setTransform(modelM, ox, 0f, o.z)
                    drawModel(rampModel, modelM, paintTint = livery)
                }
                ObstacleKind.BARRIER_JUMP -> {
                    Math3D.setTransform(modelM, ox, 0f, o.z)
                    drawModel(barrierJump, modelM)
                }
                ObstacleKind.BARRIER_ROLL -> {
                    Math3D.setTransform(modelM, ox, 0f, o.z)
                    drawModel(barrierRoll, modelM)
                }
                ObstacleKind.BARRIER_FULL -> {
                    Math3D.setTransform(modelM, ox, 0f, o.z)
                    drawModel(barrierFull, modelM)
                }
            }
        }

        // Coins & Power-Ups
        val spin = world.time * 185f
        for (p in world.pickups) {
            if (p.collected || p.z < -120f || p.z > 12f) continue
            if (p.isCoin) {
                Math3D.setTransform(modelM, p.x, p.y, p.z, ryDeg = spin + p.z * 12f)
                drawModel(coinModel, modelM)
            } else {
                val ps = 1.0f + sin(world.time * 6f) * 0.08f
                Math3D.setTransform(modelM, p.x, p.y, p.z, ryDeg = world.time * 110f, sx = ps, sy = ps, sz = ps)
                val pm = when (p.powerType) {
                    PowerType.MAGNET -> pwMagnet
                    PowerType.JETPACK -> pwJetpack
                    PowerType.SNEAKERS -> pwSneakers
                    PowerType.MULTIPLIER -> pwMulti
                }
                drawModel(pm, modelM)
            }
        }

        // Articulated Runner Hero (+ Hoverboard / Jetpack attachments!)
        drawRunner()

        // Chasing Inspector & Dog
        if (world.guardZ < 16f || world.state == GameState.TITLE || world.state == GameState.GAMEOVER) {
            drawGuard()
            drawDog()
        }

        // 3. Soft Ground/Roof Blob Shadows & Particles Pass
        GLES30.glUseProgram(spriteProg)
        GLES30.glUniformMatrix4fv(uPViewProj, 1, false, viewProjM, 0)
        GLES30.glUniform2f(uPCurve, world.curveX, world.curveY)
        GLES30.glUniform3f(uPCamPos, camX, camY, camZ)
        GLES30.glUniform1i(uPTex, 0)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glDepthMask(false)

        // Player shadow projected onto exact ground/roof height!
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texShadow)
        GLES30.glBindVertexArray(shadowQuad)
        val heightAbove = max(0f, world.playerY - world.playerGroundY)
        val shScale = Math3D.clamp(1.35f - heightAbove * 0.08f, 0.55f, 1.35f)
        val shAlpha = Math3D.clamp(0.85f - heightAbove * 0.08f, 0.25f, 0.85f)
        Math3D.setTransform(modelM, world.playerX, world.playerGroundY + 0.04f, 0f, sx = shScale, sy = 1f, sz = shScale * 1.1f)
        GLES30.glUniformMatrix4fv(uPModel, 1, false, modelM, 0)
        GLES30.glUniform4f(uPColor, 1f, 1f, 1f, shAlpha)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

        // Guard & dog shadows
        Math3D.setTransform(modelM, world.guardX, 0.04f, world.guardZ, sx = 1.4f, sy = 1f, sz = 1.4f)
        GLES30.glUniformMatrix4fv(uPModel, 1, false, modelM, 0)
        GLES30.glUniform4f(uPColor, 1f, 1f, 1f, 0.72f)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

        Math3D.setTransform(modelM, world.dogX, 0.04f, world.dogZ, sx = 0.85f, sy = 1f, sz = 0.95f)
        GLES30.glUniformMatrix4fv(uPModel, 1, false, modelM, 0)
        GLES30.glUniform4f(uPColor, 1f, 1f, 1f, 0.65f)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

        // Particles
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texGlow)
        GLES30.glBindVertexArray(particleQuad)
        for (p in world.particles) {
            if (!p.alive) continue
            val t = p.age / p.life
            val s = p.size * (1f - t * 0.5f)
            val alpha = (1f - t) * (if (p.additive) 0.95f else 0.55f)
            if (p.additive) GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
            else GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            Math3D.setTransform(modelM, p.x, p.y, p.z, sx = s, sy = s, sz = s)
            GLES30.glUniformMatrix4fv(uPModel, 1, false, modelM, 0)
            GLES30.glUniform4f(uPColor, p.r, p.g, p.b, alpha)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        }

        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun updateLightingMood() {
        // Cycles seamlessly across Sunny Morning -> Golden Sunset -> Electric Twilight every ~420m!
        val cycle = (world.distance / 420f) % 3f
        val idx0 = cycle.toInt() % 3
        val idx1 = (idx0 + 1) % 3
        val frac = Math3D.smoothStep(Math3D.clamp((cycle - idx0 - 0.55f) / 0.45f, 0f, 1f))

        Math3D.lerpColor(skyTop, moodSkyTop[idx0], moodSkyTop[idx1], frac)
        Math3D.lerpColor(skyMid, moodSkyMid[idx0], moodSkyMid[idx1], frac)
        Math3D.lerpColor(skyHor, moodSkyHor[idx0], moodSkyHor[idx1], frac)
        Math3D.lerpColor(sunCol, moodSun[idx0], moodSun[idx1], frac)
        Math3D.lerpColor(ambSky, moodAmbSky[idx0], moodAmbSky[idx1], frac)
        Math3D.lerpColor(ambGnd, moodAmbGnd[idx0], moodAmbGnd[idx1], frac)
        // Warm fog blends track horizon cleanly into sky!
        Math3D.lerpColor(fogCol, skyHor, skyMid, 0.25f)
    }

    private fun updateCamera(dt: Float) {
        val fov: Float
        val targetX: Float
        val targetY: Float
        val targetZ: Float
        val lookX: Float
        val lookY: Float
        val lookZ: Float

        if (world.state == GameState.TITLE) {
            // Dynamic cinematic framing keeping the hero dead-center above PLAY button!
            camX = sin(world.time * 0.45f) * 0.55f
            camY = 2.40f
            camZ = 6.8f
            lookX = 0f; lookY = 1.15f; lookZ = -3.0f
            fov = 54f
        } else {
            val speedFrac = Math3D.clamp((world.speed - GameWorld.BASE_SPEED) / (GameWorld.MAX_SPEED - GameWorld.BASE_SPEED), 0f, 1f)
            fov = 58f + speedFrac * 9f + (if (world.jetpackTimer > 0f) 6f else 0f)
            targetX = world.playerX * 0.68f
            targetY = 5.15f + max(0f, world.playerY) * 0.76f + (if (world.jetpackTimer > 0f) 0.9f else 0f)
            targetZ = 8.4f + (if (world.jetpackTimer > 0f) 1.5f else 0f)
            camX = Math3D.lerp(camX, targetX, min(1f, dt * 8.5f))
            camY = Math3D.lerp(camY, targetY, min(1f, dt * 7.0f))
            camZ = Math3D.lerp(camZ, targetZ, min(1f, dt * 7.0f))
            lookX = world.playerX * 0.45f
            lookY = 1.55f + max(0f, world.playerY) * 0.65f
            lookZ = -10.5f
        }

        val sh = world.shakeAmt * 0.34f
        val sx = if (sh > 0.005f) (sin(world.time * 67f) * sh) else 0f
        val sy = if (sh > 0.005f) (sin(world.time * 83f + 1.2f) * sh * 0.7f) else 0f

        Matrix.perspectiveM(projM, 0, fov, aspect, 0.3f, 165f)
        Matrix.setLookAtM(viewM, 0, camX + sx, camY + sy, camZ, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(viewProjM, 0, projM, 0, viewM, 0)
    }

    private fun drawRunner() {
        val skin = SaveData.SKINS.getOrElse(world.save.selectedSkin) { SaveData.SKINS[0] }
        val flicker = world.invulnTimer > 0f && world.jetpackTimer <= 0f && ((world.time * 18f).toInt() % 2 == 0)
        if (flicker) return

        val phase = world.runPhase
        val isRolling = world.rollTimer > 0f
        val isFlying = world.jetpackTimer > 0f
        val isBoard = world.hoverboardTimer > 0f
        val isAir = !world.onGround && !isFlying
        val isTitle = world.state == GameState.TITLE
        val isCrash = world.state == GameState.GAMEOVER

        val bob = when {
            isTitle -> abs(sin(phase)) * 0.05f
            isRolling -> -0.26f
            isFlying -> sin(world.time * 7f) * 0.06f
            isAir -> 0.0f
            isBoard -> sin(world.time * 6f) * 0.06f
            else -> abs(sin(phase)) * 0.14f
        }
        val squashY = 1f - world.landSquash * 0.45f
        val squashXZ = 1f + world.landSquash * 0.28f
        val bodyRollDeg = -world.laneBank * 22f
        val bodyPitchDeg = when {
            isCrash -> -world.crashFallProgress * 78f
            isRolling -> -65f - (1f - world.rollTimer / GameWorld.ROLL_DURATION) * 280f
            isFlying -> -52f
            isTitle -> 0f
            else -> -12f
        }
        val bodyYawDeg = when {
            isTitle -> 160f + sin(world.time * 1.1f) * 14f  // Face player on title screen!!
            isBoard -> 28f
            else -> -world.laneBank * 14f
        }

        val scaleY = (if (isRolling) 0.72f else 1f) * squashY
        val scaleXZ = (if (isRolling) 1.08f else 1f) * squashXZ
        val footLift = if (isBoard) 0.19f else 0f

        Math3D.setTransform(
            modelM,
            world.playerX,
            world.playerY + bob + footLift,
            0f,
            rxDeg = bodyPitchDeg,
            ryDeg = bodyYawDeg,
            rzDeg = bodyRollDeg,
            sx = scaleXZ, sy = scaleY, sz = scaleXZ
        )

        // Draw articulated parts with joint swings!
        val stride = when {
            isTitle -> sin(phase) * 6f
            isBoard -> 14f
            isFlying -> 18f
            isAir -> 32f
            else -> sin(phase) * 52f
        }
        val armSwing = when {
            isTitle -> sin(phase) * 10f
            isBoard -> -22f
            isFlying -> -15f
            isAir -> -36f
            else -> -sin(phase) * 56f
        }

        val hoodieCol = skin.hoodie
        val capCol = skin.cap

        // Torso & Hoodie & Head & Cap (MUST translate by joint pivot p.pivotX/Y/Z!)
        runnerModel.part("torso")?.let { p ->
            Math3D.childPivotTransform(childM, modelM, tmpM, p.pivotX, p.pivotY, p.pivotZ, 0f, 0f, 0f)
            drawUntexturedPart(p, childM, white)
        }
        runnerModel.part("hoodie")?.let { p ->
            Math3D.childPivotTransform(childM, modelM, tmpM, p.pivotX, p.pivotY, p.pivotZ, 0f, 0f, 0f)
            drawUntexturedPart(p, childM, hoodieCol)
        }
        runnerModel.part("head")?.let { p ->
            Math3D.childPivotTransform(childM, modelM, tmpM, p.pivotX, p.pivotY, p.pivotZ, 0f, if (isTitle) sin(world.time * 1.5f) * 12f else 0f, 0f)
            drawUntexturedPart(p, childM, white)
        }
        runnerModel.part("cap")?.let { p ->
            Math3D.childPivotTransform(childM, modelM, tmpM, p.pivotX, p.pivotY, p.pivotZ, 0f, if (isTitle) sin(world.time * 1.5f) * 12f else 0f, 0f)
            drawUntexturedPart(p, childM, capCol)
        }
        // Arms
        runnerModel.part("arm_l_sleeve")?.let { p ->
            Math3D.childPivotTransform(childM, modelM, tmpM, p.pivotX, p.pivotY, p.pivotZ, armSwing, 0f, if (isBoard) -18f else 0f)
            drawUntexturedPart(p, childM, hoodieCol)
            runnerModel.part("arm_l_hand")?.let { h -> drawUntexturedPart(h, childM, white) }
        }
        runnerModel.part("arm_r_sleeve")?.let { p ->
            Math3D.childPivotTransform(childM, modelM, tmpM, p.pivotX, p.pivotY, p.pivotZ, -armSwing, 0f, if (isBoard) 18f else 0f)
            drawUntexturedPart(p, childM, hoodieCol)
            runnerModel.part("arm_r_hand")?.let { h -> drawUntexturedPart(h, childM, white) }
        }
        // Legs
        runnerModel.part("leg_l")?.let { p ->
            Math3D.childPivotTransform(childM, modelM, tmpM, p.pivotX, p.pivotY, p.pivotZ, if (isBoard) -12f else stride, 0f, 0f)
            drawUntexturedPart(p, childM, white)
        }
        runnerModel.part("leg_r")?.let { p ->
            Math3D.childPivotTransform(childM, modelM, tmpM, p.pivotX, p.pivotY, p.pivotZ, if (isBoard) 18f else -stride, 0f, 0f)
            drawUntexturedPart(p, childM, white)
        }

        // Attached Hoverboard under feet!
        if (isBoard) {
            Math3D.setTransform(childM, world.playerX, world.playerY + bob * 0.4f + 0.04f, 0f, ryDeg = -world.laneBank * 14f, rzDeg = -world.laneBank * 20f)
            drawModel(boardModel, childM)
        }
        // Attached Jetpack on back!
        if (isFlying) {
            Math3D.setTransform(childM, world.playerX, world.playerY + 1.05f + bob, 0.36f, rxDeg = bodyPitchDeg * 0.9f, rzDeg = bodyRollDeg)
            drawModel(pwJetpack, childM)
        }
    }

    private fun drawGuard() {
        val phase = world.runPhase + 0.4f
        val bob = abs(sin(phase)) * 0.14f
        val isTitle = world.state == GameState.TITLE
        val yaw = if (isTitle) 155f else 0f
        Math3D.setTransform(modelM, world.guardX, bob, world.guardZ, rxDeg = if (isTitle) 0f else -10f, ryDeg = yaw)
        val stride = if (isTitle) 8f else sin(phase) * 48f
        guardModel.part("torso")?.let { p ->
            Math3D.childPivotTransform(childM, modelM, tmpM, p.pivotX, p.pivotY, p.pivotZ, 0f, 0f, 0f)
            drawUntexturedPart(p, childM, white)
        }
        guardModel.part("head")?.let { p ->
            Math3D.childPivotTransform(childM, modelM, tmpM, p.pivotX, p.pivotY, p.pivotZ, 0f, 0f, 0f)
            drawUntexturedPart(p, childM, white)
        }
        guardModel.part("arm_l")?.let { p ->
            Math3D.childPivotTransform(childM, modelM, tmpM, p.pivotX, p.pivotY, p.pivotZ, -stride, 0f, 0f)
            drawUntexturedPart(p, childM, white)
        }
        guardModel.part("arm_r")?.let { p ->
            Math3D.childPivotTransform(childM, modelM, tmpM, p.pivotX, p.pivotY, p.pivotZ, stride * 0.7f - 28f, 0f, 0f)
            drawUntexturedPart(p, childM, white)
        }
        guardModel.part("leg_l")?.let { p ->
            Math3D.childPivotTransform(childM, modelM, tmpM, p.pivotX, p.pivotY, p.pivotZ, stride, 0f, 0f)
            drawUntexturedPart(p, childM, white)
        }
        guardModel.part("leg_r")?.let { p ->
            Math3D.childPivotTransform(childM, modelM, tmpM, p.pivotX, p.pivotY, p.pivotZ, -stride, 0f, 0f)
            drawUntexturedPart(p, childM, white)
        }
    }

    private fun drawDog() {
        val phase = world.runPhase * 1.45f
        val isTitle = world.state == GameState.TITLE
        val bob = abs(sin(phase)) * 0.12f
        Math3D.setTransform(modelM, world.dogX, bob, world.dogZ, ryDeg = if (isTitle) 150f else 0f)
        val stride = if (isTitle) 6f else sin(phase) * 42f
        dogModel.part("body")?.let { p ->
            Math3D.childPivotTransform(childM, modelM, tmpM, p.pivotX, p.pivotY, p.pivotZ, 0f, 0f, 0f)
            drawUntexturedPart(p, childM, white)
        }
        dogModel.part("tail")?.let { p ->
            Math3D.childPivotTransform(childM, modelM, tmpM, p.pivotX, p.pivotY, p.pivotZ, 0f, sin(world.time * 16f) * 28f, 0f)
            drawUntexturedPart(p, childM, white)
        }
        for ((name, mult) in arrayOf("leg_fl" to 1f, "leg_fr" to -1f, "leg_bl" to -1f, "leg_br" to 1f)) {
            dogModel.part(name)?.let { p ->
                Math3D.childPivotTransform(childM, modelM, tmpM, p.pivotX, p.pivotY, p.pivotZ, stride * mult, 0f, 0f)
                drawUntexturedPart(p, childM, white)
            }
        }
    }

    private fun drawModel(model: ModelAsset, mat: FloatArray, paintTint: FloatArray = white) {
        for (p in model.parts) {
            val tint = if (p.name == "paint") paintTint else white
            drawUntexturedPart(p, mat, tint)
        }
    }

    private fun drawUntexturedPart(p: MeshPart, mat: FloatArray, tint: FloatArray) {
        GLES30.glUniformMatrix4fv(uWModel, 1, false, mat, 0)
        GLES30.glUniform3fv(uWTint, 1, tint, 0)
        GLES30.glUniform2f(uWUvScale, 1f, 1f)
        GLES30.glUniform2f(uWUvOffset, 0f, 0f)
        GLES30.glUniform1f(uWRough, p.roughness)
        GLES30.glUniform1f(uWMetal, p.metallic)
        GLES30.glUniform1f(uWEmit, p.emission)
        GLES30.glUniform1i(uWUseTex, 0)
        GLES30.glBindVertexArray(p.vao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, p.indexCount, GLES30.GL_UNSIGNED_INT, 0)
    }

    private fun drawTexturedPart(
        p: MeshPart, mat: FloatArray, texId: Int, tint: FloatArray,
        uvSx: Float, uvSy: Float, uvOx: Float, uvOy: Float
    ) {
        GLES30.glUniformMatrix4fv(uWModel, 1, false, mat, 0)
        GLES30.glUniform3fv(uWTint, 1, tint, 0)
        GLES30.glUniform2f(uWUvScale, uvSx, uvSy)
        GLES30.glUniform2f(uWUvOffset, uvOx, uvOy)
        GLES30.glUniform1f(uWRough, p.roughness)
        GLES30.glUniform1f(uWMetal, p.metallic)
        GLES30.glUniform1f(uWEmit, p.emission)
        GLES30.glUniform1i(uWUseTex, 1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glBindVertexArray(p.vao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, p.indexCount, GLES30.GL_UNSIGNED_INT, 0)
    }
}
