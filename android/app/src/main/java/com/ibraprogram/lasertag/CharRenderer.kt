package com.ibraprogram.lasertag

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.GLES20
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * يرسم شخصيات مكتبة IBRA-3D-LIBRARY (ناس وزومبي) — ملفات .ibm محوّلة من GLB بـ tools/convert_chars.py.
 * الشخصية: الطول 1، الرجلين على 0، الوجه باتجاه +Z، مع خامة (texture) واحدة.
 */
class CharRenderer(private val ctx: Context) {
    private class Model(val vbo: Int, val ibo: Int, val count: Int, val tex: Int)
    private val models = HashMap<Int, Model>()
    private val failed = HashSet<Int>()
    private var program = 0
    private var aPos = 0; private var aNor = 0; private var aUv = 0
    var uMvp = 0
        private set
    var uModel = 0
        private set
    var uLight = 0
        private set
    var uFlash = 0
        private set
    var uTint = 0
        private set
    private var uTex = 0

    fun init() {
        models.clear(); failed.clear()
        val vs = """
            uniform mat4 uMvp; uniform mat4 uModel;
            attribute vec3 aPos; attribute vec3 aNor; attribute vec2 aUv;
            varying vec2 vUv; varying vec3 vN;
            void main(){ gl_Position = uMvp * vec4(aPos,1.0); vUv = aUv; vN = normalize((uModel * vec4(aNor, 0.0)).xyz); }""".trimIndent()
        val fs = """
            precision mediump float;
            uniform sampler2D uTex; uniform float uLight; uniform float uFlash; uniform vec4 uTint;
            varying vec2 vUv; varying vec3 vN;
            void main(){
              vec3 c = texture2D(uTex, vUv).rgb;
              float d = 0.55 + 0.45 * max(dot(normalize(vN), normalize(vec3(0.3, 0.9, 0.35))), 0.0);
              c = c * d * uLight;
              c = mix(c, uTint.rgb, uTint.a);
              c = mix(c, vec3(1.0, 0.95, 0.9), uFlash);
              gl_FragColor = vec4(c, 1.0);
            }""".trimIndent()
        program = GlUtil.program(vs, fs)
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        aNor = GLES20.glGetAttribLocation(program, "aNor")
        aUv = GLES20.glGetAttribLocation(program, "aUv")
        uMvp = GLES20.glGetUniformLocation(program, "uMvp")
        uModel = GLES20.glGetUniformLocation(program, "uModel")
        uLight = GLES20.glGetUniformLocation(program, "uLight")
        uFlash = GLES20.glGetUniformLocation(program, "uFlash")
        uTint = GLES20.glGetUniformLocation(program, "uTint")
        uTex = GLES20.glGetUniformLocation(program, "uTex")
    }

    private fun load(index: Int): Model? {
        models[index]?.let { return it }
        if (index in failed) return null
        val code = Rules.CHARS.getOrNull(index) ?: return null
        return try {
            val bytes = ctx.assets.open("chars/$code.ibm").use { it.readBytes() }
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(bytes[0] == 'I'.code.toByte() && bytes[3] == '1'.code.toByte())
            bb.position(4)
            val vc = bb.int; val ic = bb.int; val jl = bb.int
            val vStart = 16; val vLen = vc * 32
            val iStart = vStart + vLen; val iLen = ic * 2
            val jStart = iStart + iLen + (if (iLen % 4 != 0) 4 - iLen % 4 else 0)

            val ids = IntArray(2); GLES20.glGenBuffers(2, ids, 0)
            val vbuf = ByteBuffer.allocateDirect(vLen).order(ByteOrder.nativeOrder()); vbuf.put(bytes, vStart, vLen).position(0)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, ids[0])
            GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, vLen, vbuf, GLES20.GL_STATIC_DRAW)
            val ibuf = ByteBuffer.allocateDirect(iLen).order(ByteOrder.nativeOrder()); ibuf.put(bytes, iStart, iLen).position(0)
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, ids[1])
            GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, iLen, ibuf, GLES20.GL_STATIC_DRAW)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0); GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)

            val bmp = BitmapFactory.decodeByteArray(bytes, jStart, jl)
            val t = IntArray(1); GLES20.glGenTextures(1, t, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
            GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
            bmp.recycle()
            Model(ids[0], ids[1], ic, t[0]).also { models[index] = it }
        } catch (e: Exception) {
            failed.add(index); null
        }
    }

    fun begin() {
        GLES20.glUseProgram(program)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glUniform1i(uTex, 0)
    }

    /** يرجع false إذا الشخصية ما انحملت (نرسم روبوت بدالها). */
    fun draw(index: Int, mvp: FloatArray, model: FloatArray, light: Float, flash: Float, tint: Int, tintAmt: Float): Boolean {
        val m = load(index) ?: return false
        GLES20.glUseProgram(program)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
        GLES20.glUniform1f(uLight, light)
        GLES20.glUniform1f(uFlash, flash)
        GLES20.glUniform4f(uTint, ((tint shr 16) and 255) / 255f, ((tint shr 8) and 255) / 255f, (tint and 255) / 255f, tintAmt)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, m.tex)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, m.vbo)
        GLES20.glEnableVertexAttribArray(aPos); GLES20.glEnableVertexAttribArray(aNor); GLES20.glEnableVertexAttribArray(aUv)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 32, 0)
        GLES20.glVertexAttribPointer(aNor, 3, GLES20.GL_FLOAT, false, 32, 12)
        GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, 32, 24)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, m.ibo)
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, m.count, GLES20.GL_UNSIGNED_SHORT, 0)
        GLES20.glDisableVertexAttribArray(aPos); GLES20.glDisableVertexAttribArray(aNor); GLES20.glDisableVertexAttribArray(aUv)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0); GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
        return true
    }
}
