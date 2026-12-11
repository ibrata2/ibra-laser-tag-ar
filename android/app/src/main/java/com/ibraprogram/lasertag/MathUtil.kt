package com.ibraprogram.lasertag

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** متجه ثلاثي بسيط. */
data class V3(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = V3(x * s, y * s, z * s)
    operator fun div(s: Float) = V3(x / s, y / s, z / s)
    fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    fun len() = sqrt(x * x + y * y + z * z)
    fun norm(): V3 { val l = len(); return if (l > 1e-6f) this / l else V3() }

    companion object {
        fun lerp(a: V3, b: V3, t: Float) = a + (b - a) * t
    }
}

fun clamp01(v: Float) = v.coerceIn(0f, 1f)
fun lerpF(a: Float, b: Float, t: Float) = a + (b - a) * t

/** زاوية الاتجاه (Yaw بالدرجات) بحيث +Z = 0 و +X = 90. */
fun yawOf(dir: V3): Float = Math.toDegrees(atan2(dir.x.toDouble(), dir.z.toDouble())).toFloat()

fun lerpAngle(a: Float, b: Float, t: Float): Float {
    val d = ((b - a) % 360f + 540f) % 360f - 180f
    return a + d * t
}

/** يدوّر نقطة حول محور Y بزاوية (درجات) بنفس اصطلاح yawOf. */
fun rotY(p: V3, deg: Float): V3 {
    val r = Math.toRadians(deg.toDouble())
    val c = cos(r).toFloat(); val s = sin(r).toFloat()
    return V3(p.x * c + p.z * s, p.y, -p.x * s + p.z * c)
}

/**
 * الفضاء المشترك: نقطة أصل على الأرض + اتجاه (yaw). كل الأجهزة تثبت نفس النقطة الحقيقية،
 * والمواقع اللي تنرسل بالشبكة تكون نسبةً لها.
 */
class SharedFrame(val origin: V3, val yaw: Float) {
    fun toShared(world: V3): V3 = rotY(world - origin, -yaw)
    fun fromShared(s: V3): V3 = rotY(s, yaw) + origin
    fun toSharedYaw(worldYaw: Float) = worldYaw - yaw
    fun fromSharedYaw(sharedYaw: Float) = sharedYaw + yaw
}

/** شعاع. */
data class Ray(val origin: V3, val dir: V3) {
    fun at(t: Float) = origin + dir * t

    fun hitSphere(c: V3, r: Float): Float? {
        val oc = origin - c
        val b = oc.dot(dir)
        val cc = oc.dot(oc) - r * r
        val disc = b * b - cc
        if (disc < 0f) return null
        val sq = sqrt(disc)
        val t = -b - sq
        if (t > 0f) return t
        val t2 = -b + sq
        return if (t2 > 0f) 0f else null
    }

    /** تقاطع مع كبسولة (قطعة a→b بنصف قطر r) — نقرّبها بعدة كرات. */
    fun hitCapsule(a: V3, b: V3, r: Float): Float? {
        var best: Float? = null
        val steps = 6
        for (i in 0..steps) {
            val c = V3.lerp(a, b, i / steps.toFloat())
            val t = hitSphere(c, r) ?: continue
            if (best == null || t < best) best = t
        }
        return best
    }
}
