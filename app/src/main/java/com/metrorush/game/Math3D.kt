package com.metrorush.game

import android.opengl.Matrix
import kotlin.math.cos
import kotlin.math.sin

object Math3D {
    fun clamp(v: Float, lo: Float, hi: Float): Float = if (v < lo) lo else if (v > hi) hi else v
    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
    fun smoothStep(t: Float): Float {
        val c = clamp(t, 0f, 1f)
        return c * c * (3f - 2f * c)
    }

    fun setTransform(
        out: FloatArray,
        tx: Float, ty: Float, tz: Float,
        rxDeg: Float = 0f, ryDeg: Float = 0f, rzDeg: Float = 0f,
        sx: Float = 1f, sy: Float = 1f, sz: Float = 1f
    ) {
        Matrix.setIdentityM(out, 0)
        Matrix.translateM(out, 0, tx, ty, tz)
        if (ryDeg != 0f) Matrix.rotateM(out, 0, ryDeg, 0f, 1f, 0f)
        if (rxDeg != 0f) Matrix.rotateM(out, 0, rxDeg, 1f, 0f, 0f)
        if (rzDeg != 0f) Matrix.rotateM(out, 0, rzDeg, 0f, 0f, 1f)
        if (sx != 1f || sy != 1f || sz != 1f) Matrix.scaleM(out, 0, sx, sy, sz)
    }

    fun childPivotTransform(
        out: FloatArray,
        parent: FloatArray,
        tmp: FloatArray,
        px: Float, py: Float, pz: Float,
        rxDeg: Float, ryDeg: Float, rzDeg: Float
    ) {
        Matrix.setIdentityM(tmp, 0)
        Matrix.translateM(tmp, 0, px, py, pz)
        if (ryDeg != 0f) Matrix.rotateM(tmp, 0, ryDeg, 0f, 1f, 0f)
        if (rxDeg != 0f) Matrix.rotateM(tmp, 0, rxDeg, 1f, 0f, 0f)
        if (rzDeg != 0f) Matrix.rotateM(tmp, 0, rzDeg, 0f, 0f, 1f)
        Matrix.multiplyMM(out, 0, parent, 0, tmp, 0)
    }

    fun lerpColor(out: FloatArray, a: FloatArray, b: FloatArray, t: Float) {
        val k = clamp(t, 0f, 1f)
        out[0] = lerp(a[0], b[0], k)
        out[1] = lerp(a[1], b[1], k)
        out[2] = lerp(a[2], b[2], k)
    }

    fun rad(deg: Float): Float = (deg * Math.PI / 180.0).toFloat()
    fun sinf(r: Float): Float = sin(r.toDouble()).toFloat()
    fun cosf(r: Float): Float = cos(r.toDouble()).toFloat()
}
