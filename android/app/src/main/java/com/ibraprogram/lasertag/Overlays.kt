package com.ibraprogram.lasertag

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import kotlin.math.min

/** أسماء اللاعبين + أشرطة الصحة فوق رؤوسهم. */
class LabelsView(ctx: Context, private val renderer: GameRenderer) : View(ctx) {
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER; style = Paint.Style.STROKE; color = 0xFF0A0C28.toInt()
    }
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val dp = resources.displayMetrics.density

    override fun onDraw(c: Canvas) {
        for (l in renderer.labels) {
            val scale = (2.5f / l.dist.coerceAtLeast(0.6f)).coerceIn(0.55f, 1.3f)
            val size = 17 * dp * scale
            text.textSize = size; stroke.textSize = size; stroke.strokeWidth = 4 * dp * scale
            val label = if (l.alive || l.hp < 0) l.name else "${l.name} (${l.respawn})"
            text.color = if (l.alive) l.color else Color.LTGRAY
            c.drawText(label, l.x, l.y, stroke)
            c.drawText(label, l.x, l.y, text)
            if (l.hp < 0) continue
            val w = 60 * dp * scale; val h = 7 * dp * scale; val top = l.y + 6 * dp * scale
            r.set(l.x - w / 2, top, l.x + w / 2, top + h)
            bar.color = 0xCC0A0C28.toInt(); c.drawRoundRect(r, h, h, bar)
            val f = clamp01(l.hp / Rules.MAX_HP.toFloat())
            r.set(l.x - w / 2, top, l.x - w / 2 + w * f, top + h)
            bar.color = if (f > 0.5f) 0xFFB4FF3B.toInt() else if (f > 0.25f) 0xFFFFD233.toInt() else 0xFFFF404C.toInt()
            if (f > 0f) c.drawRoundRect(r, h, h, bar)
        }
        postInvalidateOnAnimation()
    }
}

/** رادار دائري: أنت بالمنتصف واتجاهك لفوك، والنقاط الملونة هم اللاعبين. */
class MiniMapView(ctx: Context, private val gameRef: () -> Game?) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dp = resources.displayMetrics.density
    private val range = 10f

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val rad = min(cx, cy) - 4 * dp
        p.style = Paint.Style.FILL; p.color = 0xCC0E1230.toInt(); c.drawCircle(cx, cy, rad, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f * dp; p.color = 0xCC26D9FF.toInt(); c.drawCircle(cx, cy, rad, p)
        p.strokeWidth = 1.2f * dp; p.color = 0x5526D9FF; c.drawCircle(cx, cy, rad / 2, p)

        val g = gameRef()
        if (g != null && g.anchored) {
            val me = g.myShared; val yaw = g.mySharedYaw
            fun proj(s: V3): Triple<Float, Float, Boolean> {
                val rel = rotY(s - me, -yaw)
                var x = -rel.x / range * rad; var y = -rel.z / range * rad
                val d = Math.hypot(x.toDouble(), y.toDouble()).toFloat()
                val clamped = d > rad - 6 * dp
                if (clamped) { val k = (rad - 6 * dp) / d; x *= k; y *= k }
                return Triple(cx + x, cy + y, clamped)
            }
            // نقطة التثبيت
            val (ox, oy) = proj(V3())
            p.style = Paint.Style.FILL; p.color = 0x99FFFFFF.toInt()
            c.save(); c.rotate(45f, ox, oy); c.drawRect(ox - 4 * dp, oy - 4 * dp, ox + 4 * dp, oy + 4 * dp, p); c.restore()
            // الأغراض على الأرض
            for (it in g.items.values) {
                val (ix, iy) = proj(V3(it.x, 0f, it.z))
                p.color = when (it.type) { 0 -> 0xFFFFD233.toInt(); 1 -> 0xFFB4FF3B.toInt(); else -> 0xFF26D9FF.toInt() }
                c.drawRect(ix - 3.5f * dp, iy - 3.5f * dp, ix + 3.5f * dp, iy + 3.5f * dp, p)
            }
            // المتجر
            g.shop?.let { sh ->
                val (sx, sy) = proj(sh)
                p.color = 0xFFFFD233.toInt()
                c.drawRoundRect(sx - 7 * dp, sy - 5 * dp, sx + 7 * dp, sy + 5 * dp, 2 * dp, 2 * dp, p)
            }

            for (pl in g.players.values) {
                if (!pl.anchored) continue
                val (x, y, clamped) = proj(pl.shared)
                p.color = if (pl.alive) g.colorOf(pl) else Color.GRAY
                p.alpha = if (clamped) 150 else 255
                c.drawCircle(x, y, (if (clamped) 5f else 7.5f) * dp, p)
                p.alpha = 255
            }
        }
        // أنا
        p.style = Paint.Style.FILL; p.color = Color.WHITE
        c.drawCircle(cx, cy, 7 * dp, p)
        c.drawRect(cx - 2 * dp, cy - 18 * dp, cx + 2 * dp, cy - 4 * dp, p)
        postInvalidateDelayed(66)
    }
}

/** علامة التصويب بالمنتصف + علامة الإصابة. */
class CrosshairView(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dp = resources.displayMetrics.density
    var pulse = 0f
    var hitMark = 0f

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        pulse = (pulse - 0.08f).coerceAtLeast(0f)
        hitMark = (hitMark - 0.05f).coerceAtLeast(0f)
        val r = 22 * dp * (1f + pulse * 0.35f)
        p.style = Paint.Style.STROKE; p.strokeWidth = 3 * dp
        p.color = if (pulse > 0.05f) 0xFFFF404C.toInt() else 0xE6FFFFFF.toInt()
        c.drawCircle(cx, cy, r, p)
        p.style = Paint.Style.FILL; p.color = 0xFFFF4DBF.toInt()
        c.drawCircle(cx, cy, 4 * dp, p)
        if (hitMark > 0f) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 4 * dp
            p.color = Color.WHITE; p.alpha = (clamp01(hitMark) * 255).toInt()
            val a = 30 * dp; val b = 44 * dp
            for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1))
                c.drawLine(cx + sx * a * 0.7f, cy + sy * a * 0.7f, cx + sx * b * 0.7f, cy + sy * b * 0.7f, p)
            p.alpha = 255
        }
        postInvalidateOnAnimation()
    }
}

/** جويستك مثل ألعاب القتال: اسحب بإصبعك للحركة. يرجع (x يمين، y أمام) من -1 لـ 1. */
class JoystickView(ctx: Context, private val onMove: (Float, Float) -> Unit) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dp = resources.displayMetrics.density
    private var kx = 0f; private var ky = 0f
    private var active = false

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        val r = min(width, height) / 2f - 10 * dp
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_MOVE -> {
                active = true
                var dx = e.x - width / 2f; var dy = e.y - height / 2f
                val l = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
                if (l > r) { dx *= r / l; dy *= r / l }
                kx = dx; ky = dy
                onMove(dx / r, -dy / r)
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                active = false; kx = 0f; ky = 0f; onMove(0f, 0f)
            }
        }
        invalidate()
        return true
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = min(cx, cy) - 10 * dp
        p.style = Paint.Style.FILL; p.color = if (active) 0x5526D9FF else 0x330E1230
        c.drawCircle(cx, cy, r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 3 * dp; p.color = 0xAA26D9FF.toInt()
        c.drawCircle(cx, cy, r, p)
        p.style = Paint.Style.FILL; p.color = 0xE6FFFFFF.toInt()
        c.drawCircle(cx + kx, cy + ky, r * 0.38f, p)
        p.color = 0xFF26D9FF.toInt()
        c.drawCircle(cx + kx, cy + ky, r * 0.18f, p)
    }
}
