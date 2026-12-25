package com.ibraprogram.lasertag

import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * المؤثرات المضيئة (Additive): أشعة الليزر، الشرارات، حلقات اللاعبين على الأرض، ومؤشر التثبيت.
 * كل رأس: موقع (3) + لون (4) + إحداثي التوهج (1).
 */
class FxRenderer {
    private var program = 0
    private var aPos = 0; private var aCol = 0; private var aGlow = 0
    private var uMvp = 0; private var uPoint = 0
    private var buf: FloatBuffer = alloc(8 * 4096)
    private var count = 0
    private var points: FloatBuffer = alloc(8 * 1024)
    private var pCount = 0

    private class Beam(val from: V3, val to: V3, val color: Int, val style: Int, var t: Float = 0f)
    private class Spark(var p: V3, var v: V3, val color: Int, var life: Float, val maxLife: Float, val size: Float)
    private val beams = ArrayList<Beam>()
    private val sparks = ArrayList<Spark>()

    fun init() {
        val vs = """
            uniform mat4 uMvp; uniform float uPoint;
            attribute vec3 aPos; attribute vec4 aCol; attribute float aGlow;
            varying vec4 vCol; varying float vGlow;
            void main(){ gl_Position = uMvp * vec4(aPos,1.0); vCol = aCol; vGlow = aGlow;
              gl_PointSize = uPoint > 0.5 ? aGlow * 600.0 / max(gl_Position.w, 0.2) : 1.0; }""".trimIndent()
        val fs = """
            precision mediump float; uniform float uPoint;
            varying vec4 vCol; varying float vGlow;
            void main(){
              float f = uPoint > 0.5 ? clamp(1.0 - length(gl_PointCoord - 0.5) * 2.0, 0.0, 1.0) : clamp(1.0 - abs(vGlow), 0.0, 1.0);
              float glow = pow(f, 1.6); float core = pow(f, 7.0);
              gl_FragColor = vec4(mix(vCol.rgb, vec3(1.0), core), glow * vCol.a);
            }""".trimIndent()
        program = GlUtil.program(vs, fs)
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        aCol = GLES20.glGetAttribLocation(program, "aCol")
        aGlow = GLES20.glGetAttribLocation(program, "aGlow")
        uMvp = GLES20.glGetUniformLocation(program, "uMvp")
        uPoint = GLES20.glGetUniformLocation(program, "uPoint")
    }

    fun addShot(s: LaserShot) {
        beams.add(Beam(s.from, s.to, s.color, s.style))
        if (s.style == 2) burst(s.from, s.color, 5, 0.6f)
        else { burst(s.from, 0xFFE9A0, 8, 0.8f); point(s.from, 0xFFF2C0, 1f, 0.06f) }
        burst(s.to, s.color, if (s.hit) 26 else 8, if (s.hit) 1.2f else 0.7f)
    }

    private fun burst(p: V3, color: Int, n: Int, mul: Float) {
        repeat(n) {
            val v = V3(Random.nextFloat() - 0.5f, Random.nextFloat() - 0.5f, Random.nextFloat() - 0.5f).norm() * (Random.nextFloat() * 2.2f + 0.8f) * mul
            val life = Random.nextFloat() * 0.2f + 0.12f
            sparks.add(Spark(p, v, color, life, life, (Random.nextFloat() * 0.04f + 0.03f) * mul))
        }
    }

    // ——— بناء الشكل لكل إطار ———
    fun begin() { buf.clear(); count = 0; points.clear(); pCount = 0 }

    private fun vtx(p: V3, c: Int, a: Float, g: Float) {
        if (buf.remaining() < 8) return
        buf.put(p.x); buf.put(p.y); buf.put(p.z)
        buf.put(((c shr 16) and 255) / 255f); buf.put(((c shr 8) and 255) / 255f); buf.put((c and 255) / 255f); buf.put(a)
        buf.put(g); count++
    }

    /** خط سميك يواجه الكاميرا. */
    fun line(a: V3, b: V3, width: Float, color: Int, alpha: Float, cam: V3) {
        val dir = (b - a).norm()
        val toCam = (cam - (a + b) * 0.5f).norm()
        var side = V3(dir.y * toCam.z - dir.z * toCam.y, dir.z * toCam.x - dir.x * toCam.z, dir.x * toCam.y - dir.y * toCam.x).norm() * (width * 0.5f)
        if (side.len() < 1e-5f) side = V3(width * 0.5f, 0f, 0f)
        val a0 = a - side; val a1 = a + side; val b0 = b - side; val b1 = b + side
        vtx(a0, color, alpha, -1f); vtx(a1, color, alpha, 1f); vtx(b1, color, alpha, 1f)
        vtx(a0, color, alpha, -1f); vtx(b1, color, alpha, 1f); vtx(b0, color, alpha, -1f)
    }

    /** حلقة على الأرض. */
    fun ring(c: V3, r: Float, width: Float, color: Int, alpha: Float, cam: V3, seg: Int = 20) {
        for (i in 0 until seg) {
            val a0 = i / seg.toFloat() * 6.2832f; val a1 = (i + 1) / seg.toFloat() * 6.2832f
            line(V3(c.x + cos(a0) * r, c.y, c.z + sin(a0) * r), V3(c.x + cos(a1) * r, c.y, c.z + sin(a1) * r), width, color, alpha, cam)
        }
    }

    fun point(p: V3, color: Int, alpha: Float, size: Float) {
        if (points.remaining() < 8) return
        points.put(p.x); points.put(p.y); points.put(p.z)
        points.put(((color shr 16) and 255) / 255f); points.put(((color shr 8) and 255) / 255f); points.put((color and 255) / 255f); points.put(alpha)
        points.put(size); pCount++
    }

    /** يحدّث الأشعة والشرارات ويضيفها للإطار. */
    fun update(dt: Float, cam: V3) {
        val it = beams.iterator()
        while (it.hasNext()) {
            val b = it.next()
            val life = when (b.style) { 0 -> 0.22f; 1 -> 0.09f; else -> 0.16f }
            b.t += dt / life
            if (b.t >= 1f) { it.remove(); continue }
            val a = 1f - b.t
            when (b.style) {
                2 -> line(b.from, b.to, lerpF(0.004f, 0.02f, a), b.color, a, cam)          // ليزر
                else -> {                                                                 // سهم أو رصاصة تطير
                    val dir = b.to - b.from
                    val len = dir.len()
                    val seg = if (b.style == 0) 0.35f else 0.5f
                    val head = b.from + dir * b.t
                    val tail = b.from + dir * maxOf(0f, b.t - seg / maxOf(len, 0.01f))
                    line(tail, head, if (b.style == 0) 0.02f else 0.012f, b.color, 1f, cam)
                    if (b.style == 1 && b.t < 0.5f) point(b.from, 0xFFF2C0, 1f - b.t * 2f, 0.07f)
                }
            }
        }
        val si = sparks.iterator()
        while (si.hasNext()) {
            val s = si.next()
            s.life -= dt
            if (s.life <= 0f) { si.remove(); continue }
            s.v = s.v + V3(0f, -5f * dt, 0f)
            s.p = s.p + s.v * dt
            val k = s.life / s.maxLife
            point(s.p, s.color, k, s.size * k)
        }
    }

    fun draw(viewProj: FloatArray) {
        GLES20.glUseProgram(program)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
        GLES20.glDepthMask(false)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, viewProj, 0)
        GLES20.glEnableVertexAttribArray(aPos); GLES20.glEnableVertexAttribArray(aCol); GLES20.glEnableVertexAttribArray(aGlow)

        fun drawBuf(b: FloatBuffer, n: Int, mode: Int, isPoint: Boolean) {
            if (n == 0) return
            GLES20.glUniform1f(uPoint, if (isPoint) 1f else 0f)
            b.position(0); GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 32, b)
            b.position(3); GLES20.glVertexAttribPointer(aCol, 4, GLES20.GL_FLOAT, false, 32, b)
            b.position(7); GLES20.glVertexAttribPointer(aGlow, 1, GLES20.GL_FLOAT, false, 32, b)
            GLES20.glDrawArrays(mode, 0, n)
        }
        drawBuf(buf, count, GLES20.GL_TRIANGLES, false)
        drawBuf(points, pCount, GLES20.GL_POINTS, true)

        GLES20.glDisableVertexAttribArray(aPos); GLES20.glDisableVertexAttribArray(aCol); GLES20.glDisableVertexAttribArray(aGlow)
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun alloc(floats: Int): FloatBuffer =
        ByteBuffer.allocateDirect(floats * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
}
