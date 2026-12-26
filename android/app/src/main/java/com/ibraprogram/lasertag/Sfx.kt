package com.ibraprogram.lasertag

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** أصوات مولّدة بالكود (ما تحتاج ملفات): ليزر، إصابة، إقصاء، تعبئة... */
class Sfx(ctx: Context) {
    enum class Kind { LASER, LASER_FAR, SHOT_OLD, SHOT_OLD_FAR, SHOT_MODERN, SHOT_MODERN_FAR, PICKUP, BUY, ZOMBIE, DASH, HURT, ELIMINATED, ELIMINATION, RESPAWN, RELOAD, RELOADED, EMPTY, ANCHOR, START, END, CLICK }

    private val pool = SoundPool.Builder().setMaxStreams(8).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    ).build()
    private val ids = HashMap<Kind, Int>()
    private val rate = 22050

    init {
        val dir = File(ctx.cacheDir, "sfx").apply { mkdirs() }
        fun mk(k: Kind, dur: Float, g: (t: Float, d: Float) -> Float) {
            val f = File(dir, "${k.name}.wav")
            writeWav(f, dur, g)
            ids[k] = pool.load(f.path, 1)
        }
        mk(Kind.LASER, 0.18f) { t, d -> sq(lerpF(1900f, 320f, t / d), t) * env(t, d, 0.003f) * 0.35f }
        mk(Kind.LASER_FAR, 0.18f) { t, d -> sq(lerpF(1500f, 280f, t / d), t) * env(t, d, 0.003f) * 0.18f }
        mk(Kind.SHOT_OLD, 0.22f) { t, d -> (noise() * clamp01(1f - t / 0.05f) * 0.6f + sin(2 * PI.toFloat() * lerpF(260f, 120f, t / d) * t) * 0.5f) * env(t, d, 0.002f) * 0.6f }
        mk(Kind.SHOT_OLD_FAR, 0.22f) { t, d -> (noise() * clamp01(1f - t / 0.05f) * 0.6f + sin(2 * PI.toFloat() * lerpF(260f, 120f, t / d) * t) * 0.5f) * env(t, d, 0.002f) * 0.3f }
        mk(Kind.SHOT_MODERN, 0.25f) { t, _ -> (noise() * Math.exp(-t * 28.0).toFloat() + sin(2 * PI.toFloat() * 90f * t) * Math.exp(-t * 18.0).toFloat() * 0.6f) * 0.7f }
        mk(Kind.SHOT_MODERN_FAR, 0.25f) { t, _ -> (noise() * Math.exp(-t * 28.0).toFloat() + sin(2 * PI.toFloat() * 90f * t) * Math.exp(-t * 18.0).toFloat() * 0.6f) * 0.32f }
        mk(Kind.PICKUP, 0.3f) { t, d -> sin(2 * PI.toFloat() * (if (t < 0.1f) 660f else if (t < 0.2f) 990f else 1320f) * t) * env(t, d, 0.005f) * 0.4f }
        mk(Kind.BUY, 0.35f) { t, d -> sq(if (t < 0.12f) 1046f else 1568f, t) * env(t, d, 0.005f) * 0.25f }
        mk(Kind.ZOMBIE, 0.5f) { t, d -> (noise() * 0.35f + sin(2 * PI.toFloat() * (85f + sin(2 * PI.toFloat() * 7f * t) * 25f) * t) * 0.8f) * env(t, d, 0.03f) * 0.55f }
        mk(Kind.DASH, 0.22f) { t, d -> noise() * env(t, d, 0.02f) * clamp01(1f - t / d) * 0.45f }
        mk(Kind.HURT, 0.25f) { t, d -> (noise() * 0.5f + sin(2 * PI.toFloat() * lerpF(180f, 60f, t / d) * t)) * env(t, d, 0.002f) * 0.6f }
        mk(Kind.ELIMINATED, 0.7f) { t, d -> sq(lerpF(400f, 70f, t / d), t) * env(t, d, 0.01f) * 0.35f }
        mk(Kind.ELIMINATION, 0.45f) { t, d -> sq(if (t < 0.15f) 660f else if (t < 0.3f) 880f else 1320f, t) * env(t, d, 0.005f) * 0.3f }
        mk(Kind.RESPAWN, 0.5f) { t, d -> sin(2 * PI.toFloat() * lerpF(300f, 1200f, t / d) * t) * env(t, d, 0.02f) * 0.4f }
        mk(Kind.RELOAD, 0.2f) { t, _ -> (if (t < 0.05f || (t > 0.12f && t < 0.16f)) noise() else 0f) * 0.5f }
        mk(Kind.RELOADED, 0.12f) { t, d -> sq(1500f, t) * env(t, d, 0.002f) * 0.25f }
        mk(Kind.EMPTY, 0.06f) { t, d -> noise() * env(t, d, 0.001f) * 0.4f }
        mk(Kind.ANCHOR, 0.35f) { t, d -> sin(2 * PI.toFloat() * (if (t < 0.12f) 880f else 1320f) * t) * env(t, d, 0.005f) * 0.45f }
        mk(Kind.START, 0.6f) { t, d -> sq(if (t < 0.2f) 523f else if (t < 0.4f) 659f else 784f, t) * env(t, d, 0.01f) * 0.3f }
        mk(Kind.END, 0.8f) { t, d -> sq(if (t < 0.27f) 784f else if (t < 0.54f) 659f else 523f, t) * env(t, d, 0.01f) * 0.3f }
        mk(Kind.CLICK, 0.04f) { t, d -> sq(2200f, t) * env(t, d, 0.001f) * 0.2f }
    }

    fun play(k: Kind) { ids[k]?.let { pool.play(it, 1f, 1f, 1, 0, 1f) } }
    fun release() = pool.release()

    private fun sq(f: Float, t: Float) = if (sin(2 * PI.toFloat() * f * t) >= 0f) 1f else -1f
    private fun noise() = Random.nextFloat() * 2f - 1f
    private fun env(t: Float, d: Float, a: Float) = clamp01(t / a) * clamp01(1f - t / d)

    private fun writeWav(f: File, dur: Float, g: (Float, Float) -> Float) {
        val n = (dur * rate).toInt()
        val bb = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()); bb.putInt(36 + n * 2); bb.put("WAVE".toByteArray())
        bb.put("fmt ".toByteArray()); bb.putInt(16); bb.putShort(1); bb.putShort(1)
        bb.putInt(rate); bb.putInt(rate * 2); bb.putShort(2); bb.putShort(16)
        bb.put("data".toByteArray()); bb.putInt(n * 2)
        for (i in 0 until n) bb.putShort((g(i / rate.toFloat(), dur).coerceIn(-1f, 1f) * 32000).toInt().toShort())
        FileOutputStream(f).use { it.write(bb.array()) }
    }
}
