package com.metrorush.game

import android.content.Context
import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer

class MeshPart(
    val name: String,
    val vao: Int,
    val indexCount: Int,
    val pivotX: Float,
    val pivotY: Float,
    val pivotZ: Float,
    val roughness: Float,
    val metallic: Float,
    val emission: Float,
    val textured: Boolean
)

class ModelAsset(val parts: List<MeshPart>) {
    private val map = parts.associateBy { it.name }
    fun part(name: String): MeshPart? = map[name]
}

object MeshLoader {

    fun loadMbm(context: Context, assetPath: String): ModelAsset {
        val bytes = context.assets.open(assetPath).use { it.readBytes() }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(4)
        buf.get(magic)
        require(String(magic) == "MBM1") { "Invalid MBM magic in $assetPath" }
        val partCount = buf.int
        val parts = ArrayList<MeshPart>(partCount)
        for (p in 0 until partCount) {
            val nameLen = buf.short.toInt() and 0xFFFF
            val nameBytes = ByteArray(nameLen)
            buf.get(nameBytes)
            val name = String(nameBytes, Charsets.UTF_8)
            val textured = buf.get().toInt() != 0
            val px = buf.float
            val py = buf.float
            val pz = buf.float
            // baseColor rgba (currently white; vertex colors carry shading)
            buf.float; buf.float; buf.float; buf.float
            val roughness = buf.float
            val metallic = buf.float
            val emission = buf.float

            val vCount = buf.int
            val floats = FloatArray(vCount * 11)
            for (i in floats.indices) floats[i] = buf.float
            val iCount = buf.int
            val indices = IntArray(iCount)
            for (i in indices.indices) indices[i] = buf.int

            val vao = uploadMesh(floats, indices)
            parts.add(MeshPart(name, vao, iCount, px, py, pz, roughness, metallic, emission, textured))
        }
        return ModelAsset(parts)
    }

    fun uploadMesh(floats: FloatArray, indices: IntArray): Int {
        val vaoArr = IntArray(1)
        val vboArr = IntArray(1)
        val eboArr = IntArray(1)
        GLES30.glGenVertexArrays(1, vaoArr, 0)
        GLES30.glGenBuffers(1, vboArr, 0)
        GLES30.glGenBuffers(1, eboArr, 0)

        val vao = vaoArr[0]
        GLES30.glBindVertexArray(vao)

        val vb: FloatBuffer = ByteBuffer.allocateDirect(floats.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        vb.put(floats).position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboArr[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, floats.size * 4, vb, GLES30.GL_STATIC_DRAW)

        val ib: IntBuffer = ByteBuffer.allocateDirect(indices.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer()
        ib.put(indices).position(0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, eboArr[0])
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, ib, GLES30.GL_STATIC_DRAW)

        val stride = 11 * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, stride, 6 * 4)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 3, GLES30.GL_FLOAT, false, stride, 8 * 4)

        GLES30.glBindVertexArray(0)
        return vao
    }

    /** Creates a subdivided horizontal ground strip or vertical wall plane (smoothly follows world curve!). */
    fun createSubdividedPlane(
        width: Float, length: Float, segsX: Int, segsZ: Int,
        uTile: Float, vTile: Float,
        r: Float = 1f, g: Float = 1f, b: Float = 1f
    ): MeshPart {
        val cols = segsX + 1
        val rows = segsZ + 1
        val verts = FloatArray(cols * rows * 11)
        var ptr = 0
        for (iz in 0 until rows) {
            val tz = iz.toFloat() / segsZ
            val z = (tz - 0.5f) * length
            for (ix in 0 until cols) {
                val tx = ix.toFloat() / segsX
                val x = (tx - 0.5f) * width
                verts[ptr++] = x; verts[ptr++] = 0f; verts[ptr++] = z
                verts[ptr++] = 0f; verts[ptr++] = 1f; verts[ptr++] = 0f
                verts[ptr++] = tx * uTile; verts[ptr++] = tz * vTile
                verts[ptr++] = r; verts[ptr++] = g; verts[ptr++] = b
            }
        }
        val indices = IntArray(segsX * segsZ * 6)
        var ip = 0
        for (iz in 0 until segsZ) {
            for (ix in 0 until segsX) {
                val a = iz * cols + ix
                val b0 = a + 1
                val c = a + cols
                val d = c + 1
                indices[ip++] = a; indices[ip++] = c; indices[ip++] = b0
                indices[ip++] = b0; indices[ip++] = c; indices[ip++] = d
            }
        }
        return MeshPart("plane", uploadMesh(verts, indices), indices.size, 0f, 0f, 0f, 0.85f, 0.0f, 0.0f, true)
    }

    /** Creates a subdivided vertical box (textured wall/building facade) resting on y=0! */
    fun createTexturedBox(w: Float, h: Float, d: Float, uTile: Float = 1f, vTile: Float = 1f): MeshPart {
        val hw = w * 0.5f
        val hd = d * 0.5f
        val listV = ArrayList<Float>()
        val listI = ArrayList<Int>()
        fun addFace(p0: FloatArray, p1: FloatArray, p2: FloatArray, p3: FloatArray, n: FloatArray, uMax: Float, vMax: Float) {
            val base = listV.size / 11
            val pts = arrayOf(p0, p1, p2, p3)
            val uvs = arrayOf(floatArrayOf(0f, vMax), floatArrayOf(uMax, vMax), floatArrayOf(uMax, 0f), floatArrayOf(0f, 0f))
            for (k in 0..3) {
                listV.add(pts[k][0]); listV.add(pts[k][1]); listV.add(pts[k][2])
                listV.add(n[0]); listV.add(n[1]); listV.add(n[2])
                listV.add(uvs[k][0]); listV.add(uvs[k][1])
                listV.add(1f); listV.add(1f); listV.add(1f)
            }
            listI.add(base); listI.add(base + 1); listI.add(base + 2)
            listI.add(base); listI.add(base + 2); listI.add(base + 3)
        }
        // Front (+Z), Back (-Z), Left (-X), Right (+X), Top (+Y)
        addFace(floatArrayOf(-hw, 0f, hd), floatArrayOf(hw, 0f, hd), floatArrayOf(hw, h, hd), floatArrayOf(-hw, h, hd), floatArrayOf(0f, 0f, 1f), uTile, vTile)
        addFace(floatArrayOf(hw, 0f, -hd), floatArrayOf(-hw, 0f, -hd), floatArrayOf(-hw, h, -hd), floatArrayOf(hw, h, -hd), floatArrayOf(0f, 0f, -1f), uTile, vTile)
        addFace(floatArrayOf(-hw, 0f, -hd), floatArrayOf(-hw, 0f, hd), floatArrayOf(-hw, h, hd), floatArrayOf(-hw, h, -hd), floatArrayOf(-1f, 0f, 0f), uTile, vTile)
        addFace(floatArrayOf(hw, 0f, hd), floatArrayOf(hw, 0f, -hd), floatArrayOf(hw, h, -hd), floatArrayOf(hw, h, hd), floatArrayOf(1f, 0f, 0f), uTile, vTile)
        addFace(floatArrayOf(-hw, h, hd), floatArrayOf(hw, h, hd), floatArrayOf(hw, h, -hd), floatArrayOf(-hw, h, -hd), floatArrayOf(0f, 1f, 0f), 1f, 1f)
        val vao = uploadMesh(listV.toFloatArray(), listI.toIntArray())
        return MeshPart("box", vao, listI.size, 0f, 0f, 0f, 0.72f, 0.05f, 0.0f, true)
    }

    /** Fullscreen NDC quad for Sky Dome. */
    fun createSkyQuad(): Int {
        val data = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        val vaoA = IntArray(1); val vboA = IntArray(1)
        GLES30.glGenVertexArrays(1, vaoA, 0)
        GLES30.glGenBuffers(1, vboA, 0)
        GLES30.glBindVertexArray(vaoA[0])
        val b = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        b.put(data).position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboA[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, b, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glBindVertexArray(0)
        return vaoA[0]
    }

    /** Unit quad for billboard particles & flat ground shadow discs. */
    fun createSpriteQuad(horizontal: Boolean): Int {
        val data = if (horizontal) {
            floatArrayOf(
                -0.5f, 0f, 0.5f, 0f, 1f,
                 0.5f, 0f, 0.5f, 1f, 1f,
                -0.5f, 0f, -0.5f, 0f, 0f,
                 0.5f, 0f, -0.5f, 1f, 0f
            )
        } else {
            floatArrayOf(
                -0.5f, -0.5f, 0f, 0f, 1f,
                 0.5f, -0.5f, 0f, 1f, 1f,
                -0.5f,  0.5f, 0f, 0f, 0f,
                 0.5f,  0.5f, 0f, 1f, 0f
            )
        }
        val vaoA = IntArray(1); val vboA = IntArray(1)
        GLES30.glGenVertexArrays(1, vaoA, 0)
        GLES30.glGenBuffers(1, vboA, 0)
        GLES30.glBindVertexArray(vaoA[0])
        val b = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        b.put(data).position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboA[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, data.size * 4, b, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 20, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 20, 12)
        GLES30.glBindVertexArray(0)
        return vaoA[0]
    }
}
