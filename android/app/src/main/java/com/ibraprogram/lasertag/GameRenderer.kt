package com.ibraprogram.lasertag

import android.content.Context
import android.graphics.BitmapFactory
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import com.google.ar.core.Anchor
import com.google.ar.core.AugmentedImage
import com.google.ar.core.AugmentedImageDatabase
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

enum class AnchorMode { MARKER, MANUAL }

/** معلومات اسم اللاعب فوق راسه (تنرسم بالواجهة). */
class Label(val x: Float, val y: Float, val name: String, val color: Int, val hp: Int, val alive: Boolean, val respawn: Int, val dist: Float)

/**
 * يرسم الكاميرا + الأرضيات + الروبوتات + الليزر، ويدير تثبيت الفضاء المشترك والرمي.
 * برمجة وتطوير ابراهيم الخزرجي
 */
class GameRenderer(private val ctx: Context, private val rotation: () -> Int) : GLSurfaceView.Renderer {
    @Volatile var session: Session? = null
    @Volatile var game: Game? = null

    private val bg = BackgroundRenderer()
    private val planes = PlaneRenderer()
    private val shader = MeshShader()
    private val fx = FxRenderer()
    private val chars = CharRenderer(ctx)
    private lateinit var bodyMesh: Mesh
    private lateinit var detailMesh: Mesh
    private lateinit var weaponMeshes: List<Mesh>
    private lateinit var ammoMesh: Mesh
    private lateinit var healthMesh: Mesh
    private lateinit var shopMesh: Mesh
    private val fpModel = FloatArray(16); private val camMat = FloatArray(16); private val tmp = FloatArray(16)
    private var recoil = 0f
    private var lastShotSeq = 0

    private val proj = FloatArray(16); private val view = FloatArray(16); private val vp = FloatArray(16)
    private val model = FloatArray(16); private val mvp = FloatArray(16)
    private var width = 1; private var height = 1
    private var lastTime = 0L

    // ——— حالة تقرأها الواجهة ———
    @Volatile var tracking = false
    @Volatile var trackingHint: String? = null
    @Volatile var hasFloor = false
    @Volatile var reticleValid = false
    @Volatile var markerProgress = 0f
    @Volatile var labels: List<Label> = emptyList()
    @Volatile var mode = AnchorMode.MARKER
    @Volatile var manualPlaced = false
    @Volatile var yawOffset = 0f
    @Volatile var camYaw = 0f
    @Volatile var markerSupported = true

    // ——— طلبات من الواجهة ———
    @Volatile var fireRequested = false
    @Volatile var confirmRequested = false
    @Volatile var placeRequested = false
    @Volatile var reanchorRequested = false
    @Volatile var placeShopRequested = false

    private var anchor: Anchor? = null
    private var reticlePose: Pose? = null
    private var baseYaw = 0f
    private var stableFrames = 0
    private var light = 1f
    private var dbConfigured = false
    var onAnchored: (() -> Unit)? = null

    // ———————————————————————————— GL

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        Mesh.invalidateAll()
        bg.init(); planes.init(); shader.init(); fx.init(); chars.init()
        buildMeshes()
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w; height = h
        GLES20.glViewport(0, 0, w, h)
        session?.setDisplayGeometry(rotation(), w, h)
    }

    private fun buildMeshes() {
        val W = 0xFFFFFF
        val b = MeshBuilder()
        // جسم كبسولة يطفو تحت الراس
        b.sphere(V3(0f, -0.42f, 0f), 0.27f, W, 8, 4)
        b.cylinder(V3(0f, -0.95f, 0f), 0.27f, 0.53f, W, 8)
        b.sphere(V3(0f, -0.95f, 0f), 0.27f, W, 8, 4)
        b.sphere(V3(0f, 0f, 0f), 0.2f, W, 8, 5)                          // الراس
        b.cylinder(V3(-0.08f, 0.17f, 0f), 0.012f, 0.18f, W, 5)              // الهوائي
        b.sphere(V3(-0.08f, 0.37f, 0f), 0.045f, W, 6, 4)
        bodyMesh = b.build()

        val d = MeshBuilder()
        d.box(0f, 0.02f, 0.165f, 0.3f, 0.11f, 0.08f, 0x1E2140)              // الشاشة (الفايزر)
        d.box(0.07f, 0.035f, 0.21f, 0.06f, 0.025f, 0.01f, 0x7FE8FF)         // لمعة
        d.cylinder(V3(0f, -0.72f, 0f), 0.285f, 0.07f, 0x2A2D4A, 8)          // حزام
        detailMesh = d.build()

        weaponMeshes = Weapons.ALL.map { w -> MeshBuilder().also { w.build(it) }.build() }

        ammoMesh = MeshBuilder().apply {
            box(0f, 0f, 0f, 0.22f, 0.14f, 0.14f, 0x4A5530, 0x5E6B3C)
            box(0f, 0f, 0f, 0.225f, 0.03f, 0.145f, 0xFFD233)
            for (i in -1..1) cylinder(V3(i * 0.05f, 0.07f, 0f), 0.012f, 0.05f, 0xD4A637, 6)
        }.build()
        healthMesh = MeshBuilder().apply {
            box(0f, 0f, 0f, 0.2f, 0.16f, 0.14f, 0xF5F5F5)
            box(0f, 0f, 0.072f, 0.12f, 0.035f, 0.01f, 0xFF404C); box(0f, 0f, 0.072f, 0.035f, 0.12f, 0.01f, 0xFF404C)
            box(0f, 0f, -0.072f, 0.12f, 0.035f, 0.01f, 0xFF404C); box(0f, 0f, -0.072f, 0.035f, 0.12f, 0.01f, 0xFF404C)
        }.build()
        shopMesh = MeshBuilder().apply {
            box(0f, 0f, 0f, 0.7f, 0.5f, 0.08f, 0x1E2140)                     // اللوحة
            box(0f, 0f, 0.045f, 0.62f, 0.4f, 0.01f, 0x26D9FF)                 // الشاشة
            box(0f, 0.3f, 0.02f, 0.72f, 0.1f, 0.1f, 0xFFD233)                 // اللافتة
            box(-0.18f, -0.02f, 0.06f, 0.12f, 0.08f, 0.05f, 0x4A5530)         // ذخيرة
            box(0f, -0.02f, 0.06f, 0.12f, 0.1f, 0.05f, 0x2E9BFF)              // درع
            box(0.18f, -0.02f, 0.06f, 0.1f, 0.1f, 0.05f, 0xF5F5F5)            // صحة
            box(0.18f, -0.02f, 0.088f, 0.06f, 0.018f, 0.005f, 0xFF404C); box(0.18f, -0.02f, 0.088f, 0.018f, 0.06f, 0.005f, 0xFF404C)
        }.build()
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val s = session ?: return
        val g = game
        val t = SystemClock.elapsedRealtime()
        val dt = if (lastTime == 0L) 0.016f else ((t - lastTime) / 1000f).coerceIn(0.001f, 0.1f)
        lastTime = t

        if (bg.textureId != -1) s.setCameraTextureName(bg.textureId)
        s.setDisplayGeometry(rotation(), width, height)
        val frame: Frame = try { s.update() } catch (e: Exception) { return }
        val camera = frame.camera
        bg.draw(frame)

        tracking = camera.trackingState == TrackingState.TRACKING
        trackingHint = if (tracking) null else when (camera.trackingFailureReason) {
            TrackingFailureReason.INSUFFICIENT_LIGHT -> "الإضاءة قليلة — شغّل ضوء الغرفة"
            TrackingFailureReason.EXCESSIVE_MOTION -> "حرّك الموبايل أبطأ"
            TrackingFailureReason.INSUFFICIENT_FEATURES -> "وجّه الكاميرا على أرضية أو أثاث فيه تفاصيل"
            TrackingFailureReason.CAMERA_UNAVAILABLE -> "الكاميرا غير متاحة"
            else -> "حرّك الموبايل ببطء حتى يتعرف على المكان"
        }
        if (!tracking) { g?.tick(); labels = emptyList(); return }

        // إضاءة الغرفة الحقيقية (مكاتب): نحصرها حتى الألوان تبقى واضحة
        val le = frame.lightEstimate
        if (le.state == com.google.ar.core.LightEstimate.State.VALID) {
            val target = (le.pixelIntensity * 2.2f).coerceIn(0.8f, 1.25f)
            light = lerpF(light, target, 0.05f)
        }

        camera.getProjectionMatrix(proj, 0, 0.05f, 50f)
        camera.getViewMatrix(view, 0)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)

        val cp = camera.displayOrientedPose
        val camPos = V3(cp.tx(), cp.ty(), cp.tz())
        val z = cp.zAxis
        val fwd = V3(-z[0], -z[1], -z[2])
        camYaw = yawOf(V3(fwd.x, 0f, fwd.z))

        val allPlanes = s.getAllTrackables(Plane::class.java)
        val floorY = findFloor(allPlanes)
        hasFloor = floorY != null

        if (reanchorRequested) {
            reanchorRequested = false
            anchor?.detach(); anchor = null
            g?.frame = null
            resetFlow()
        }

        // ——— الفضاء المشترك ———
        val a = anchor
        if (a != null && a.trackingState != TrackingState.STOPPED) {
            val ap = a.pose
            val az = ap.zAxis
            val yaw = yawOf(V3(az[0], 0f, az[2]))
            // الإزاحة بالجويستك = نحرك نقطة الأصل بعكس اتجاه الحركة
            val off = g?.moveOffset ?: V3()
            g?.frame = SharedFrame(V3(ap.tx(), ap.ty(), ap.tz()) - rotY(off, yaw), yaw)
        }

        val f = g?.frame
        if (g != null && g.inRoom && f == null) {
            planes.draw(allPlanes, vp)
            updateAnchorFlow(s, frame, camPos, fwd, floorY)
        }

        // موقعي بالفضاء المشترك
        if (g != null) g.camWorld = camPos
        if (g != null && f != null) {
            g.applyMovement(dt, camYaw - f.yaw)
            g.myShared = f.toShared(camPos)
            g.mySharedYaw = f.toSharedYaw(camYaw)
        }

        // وضع متجر الحايط حيث تأشر الكاميرا
        if (placeShopRequested) {
            placeShopRequested = false
            if (g != null && f != null) {
                var pos: V3? = null
                val hits = try { frame.hitTest(width / 2f, height / 2f) } catch (_: Exception) { emptyList() }
                for (h in hits) {
                    val tr = h.trackable
                    if (tr is Plane && tr.type == Plane.Type.VERTICAL) {
                        val hp = h.hitPose; val n = hp.yAxis
                        pos = V3(hp.tx() + n[0] * 0.05f, hp.ty(), hp.tz() + n[2] * 0.05f); break
                    }
                }
                if (pos == null) pos = camPos + V3(fwd.x, 0f, fwd.z).norm() * 1.2f + V3(0f, -0.25f, 0f)
                val sp = f.toShared(pos)
                g.placeShop(sp, yawOf(V3(g.myShared.x - sp.x, 0f, g.myShared.z - sp.z)))
            }
        }

        // الرمي
        if (fireRequested) {
            fireRequested = false
            if (g != null && f != null && g.tryFire()) shoot(g, camPos, fwd, cp)
        }

        g?.tick()

        // ——— الرسم ———
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        fx.begin()
        val newLabels = ArrayList<Label>()
        if (g != null && f != null) {
            while (true) { val shot = g.shots.poll() ?: break; fx.addShot(shot) }
            shader.begin()
            for (p in g.players.values) {
                if (!p.anchored) { p.hasPose = false; continue }
                val tw = f.fromShared(p.shared)
                val ty = f.fromSharedYaw(p.sharedYaw)
                if (!p.hasPose) { p.world = tw; p.worldYaw = ty; p.hasPose = true }
                val k = 1f - Math.exp(-14.0 * dt).toFloat()
                p.world = V3.lerp(p.world, tw, k)
                p.worldYaw = lerpAngle(p.worldYaw, ty, k)
                p.flash = (p.flash - dt * 5f).coerceAtLeast(0f)

                val blink = p.protectedNow && (t / 120) % 2 == 0L
                // مقدار الحركة (للمشية)
                val moved = (p.world - p.prevWorld).len() / dt
                p.moveAmt = lerpF(p.moveAmt, clamp01(moved / 0.5f), 0.15f)
                p.prevWorld = p.world
                if (!p.alive) { if (p.deadSince == 0L) p.deadSince = t } else p.deadSince = 0L
                if (p.model >= 0) {
                    if (!blink && (p.alive || t - p.deadSince < 1600)) drawCharacter(p, t, f.origin.y)
                } else if (p.alive && !blink) drawAvatar(p, t)
                fx.ring(V3(p.world.x, f.origin.y + 0.01f, p.world.z), 0.35f, 0.025f,
                    if (p.alive) g.colorOf(p) else 0x808080, if (p.alive) 0.9f else 0.4f, camPos)

                val head = p.world + V3(0f, if (p.model >= 0) 0.32f else 0.5f, 0f)
                project(head)?.let { (sx, sy) ->
                    newLabels.add(Label(sx, sy, p.name, g.colorOf(p), p.hp, p.alive, p.respawnLeft, (p.world - camPos).len()))
                }
            }

            // الأغراض على الأرض
            val spin = (t % 4000L) / 4000f * 360f
            for (it in g.items.values) {
                val bob = sin(t / 400.0 + it.id).toFloat() * 0.03f
                val wpos = f.fromShared(V3(it.x, 0.28f + bob, it.z))
                val mesh = when (it.type) { 0 -> ammoMesh; 1 -> healthMesh; else -> weaponMeshes.getOrNull(it.weapon) ?: ammoMesh }
                drawMesh(mesh, wpos, spin, if (it.type == 2) 1.3f else 1f, 0.15f * (0.5f + 0.5f * sin(t / 250.0).toFloat()))
                val rc = when (it.type) { 0 -> 0xFFD233; 1 -> 0xB4FF3B; else -> 0x26D9FF }
                fx.ring(V3(wpos.x, f.origin.y + 0.012f, wpos.z), 0.22f, 0.02f, rc, 0.9f, camPos, 16)
                fx.line(V3(wpos.x, f.origin.y + 0.01f, wpos.z), V3(wpos.x, f.origin.y + 0.6f, wpos.z), 0.05f, rc, 0.25f, camPos)
            }

            // متجر الحايط
            g.shop?.let { sh ->
                val wpos = f.fromShared(sh)
                drawMesh(shopMesh, wpos, f.fromSharedYaw(g.shopYaw), 1f, if (g.nearShop) 0.12f else 0f)
                project(wpos + V3(0f, 0.45f, 0f))?.let { (sx, sy) ->
                    newLabels.add(Label(sx, sy, "متجر الحايط", 0xFFFFD233.toInt(), -1, true, 0, (wpos - camPos).len()))
                }
            }
            shader.end()
        }
        if (g != null && g.inRoom && f == null) drawReticle(camPos)
        fx.update(dt, camPos)
        fx.draw(vp)

        // سلاحي بيدي (منظور الشخص الأول) — فوق كل شي
        if (g != null && f != null && g.alive && g.phase != Phase.ENDED) {
            val wm = weaponMeshes.getOrNull(g.weapon)
            if (wm != null) {
                if (g.shotSeq != lastShotSeq) { lastShotSeq = g.shotSeq; recoil = 1f }
                recoil = (recoil - dt * 7f).coerceAtLeast(0f)
                GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT)
                shader.begin()
                fpMatrix(cp, g.reloading)
                Matrix.multiplyMM(mvp, 0, vp, 0, fpModel, 0)
                GLES20.glUniformMatrix4fv(shader.uMvp, 1, false, mvp, 0)
                GLES20.glUniformMatrix4fv(shader.uModel, 1, false, fpModel, 0)
                GLES20.glUniform1f(shader.uAlpha, 1f)
                GLES20.glUniform1f(shader.uFlash, recoil * 0.25f)
                GLES20.glUniform3f(shader.uTint, light, light, light)
                wm.draw(shader)
                shader.end()
            }
        }
        labels = newLabels

        while (true) { val k = g?.sounds?.poll() ?: break; soundSink?.invoke(k) }
    }

    var soundSink: ((Sfx.Kind) -> Unit)? = null

    /** مصفوفة السلاح أمام الكاميرا (تحت يمين) مع ارتداد الطلقة وحركة التعبئة. */
    private fun fpMatrix(cp: Pose, reloading: Boolean) {
        cp.toMatrix(camMat, 0)
        Matrix.setIdentityM(tmp, 0)
        val dip = if (reloading) 0.06f else 0f
        Matrix.translateM(tmp, 0, 0.09f, -0.13f - dip, -0.42f + recoil * 0.04f)
        Matrix.rotateM(tmp, 0, recoil * 9f + (if (reloading) -25f else 0f), 1f, 0f, 0f)
        Matrix.rotateM(tmp, 0, 180f, 0f, 1f, 0f)
        Matrix.scaleM(tmp, 0, 0.5f, 0.5f, 0.5f)
        Matrix.multiplyMM(fpModel, 0, camMat, 0, tmp, 0)
    }

    private fun drawMesh(mesh: Mesh, pos: V3, yaw: Float, scale: Float, flash: Float) {
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, pos.x, pos.y, pos.z)
        Matrix.rotateM(model, 0, yaw, 0f, 1f, 0f)
        Matrix.scaleM(model, 0, scale, scale, scale)
        Matrix.multiplyMM(mvp, 0, vp, 0, model, 0)
        GLES20.glUniformMatrix4fv(shader.uMvp, 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(shader.uModel, 1, false, model, 0)
        GLES20.glUniform1f(shader.uAlpha, 1f)
        GLES20.glUniform1f(shader.uFlash, flash)
        GLES20.glUniform3f(shader.uTint, light, light, light)
        mesh.draw(shader)
    }

    /** شخصية ثري دي (ناس/زومبي) مع مشية وميلان وسقوط عند الإقصاء. */
    private fun drawCharacter(p: RemotePlayer, t: Long, floorY: Float) {
        val h = if (p.zombie) Rules.ZOMBIE_H else Rules.PERSON_H
        val ts = t / 1000.0
        val walk = p.moveAmt
        val bob = (kotlin.math.abs(sin(ts * (if (p.zombie) 5.0 else 8.0) + p.color)) * 0.035 * walk).toFloat()
        val sway = (sin(ts * (if (p.zombie) 2.5 else 4.0) + p.color) * (if (p.zombie) 6.0 else 3.0) * (0.4 + walk)).toFloat()
        val lean = if (p.zombie) 9f else 2f * walk
        val fall = if (p.deadSince > 0) clamp01((t - p.deadSince) / 450f) else 0f
        val sink = if (p.deadSince > 0) clamp01((t - p.deadSince - 900) / 700f) * 0.5f else 0f
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, p.world.x, floorY + bob - sink, p.world.z)
        Matrix.rotateM(model, 0, p.worldYaw, 0f, 1f, 0f)
        Matrix.rotateM(model, 0, sway, 0f, 0f, 1f)
        Matrix.rotateM(model, 0, lean - fall * 88f, 1f, 0f, 0f)
        Matrix.scaleM(model, 0, h, h, h)
        Matrix.multiplyMM(mvp, 0, vp, 0, model, 0)
        shader.end()
        val ok = chars.draw(p.model, mvp, model, light, p.flash * 0.6f, game?.colorOf(p) ?: 0xFFFFFF, 0f)
        shader.begin()
        if (!ok) { drawAvatar(p, t); return }
        // سلاح الناس بيدهم
        if (p.alive && !p.zombie) weaponMeshes.getOrNull(p.weapon)?.let { wm ->
            Matrix.setIdentityM(model, 0)
            Matrix.translateM(model, 0, p.world.x, p.world.y, p.world.z)
            Matrix.rotateM(model, 0, p.worldYaw, 0f, 1f, 0f)
            Matrix.translateM(model, 0, Game.BOT_GUN.x, Game.BOT_GUN.y, Game.BOT_GUN.z)
            Matrix.scaleM(model, 0, Game.GUN_SCALE, Game.GUN_SCALE, Game.GUN_SCALE)
            Matrix.multiplyMM(mvp, 0, vp, 0, model, 0)
            GLES20.glUniformMatrix4fv(shader.uMvp, 1, false, mvp, 0)
            GLES20.glUniformMatrix4fv(shader.uModel, 1, false, model, 0)
            GLES20.glUniform1f(shader.uAlpha, 1f)
            GLES20.glUniform1f(shader.uFlash, 0f)
            GLES20.glUniform3f(shader.uTint, light, light, light)
            wm.draw(shader)
        }
    }

    private fun drawAvatar(p: RemotePlayer, t: Long) {
        val bob = sin(t / 1000.0 * 3.0 + p.color).toFloat() * 0.015f
        Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, p.world.x, p.world.y + bob, p.world.z)
        Matrix.rotateM(model, 0, p.worldYaw, 0f, 1f, 0f)
        Matrix.multiplyMM(mvp, 0, vp, 0, model, 0)
        GLES20.glUniformMatrix4fv(shader.uMvp, 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(shader.uModel, 1, false, model, 0)
        GLES20.glUniform1f(shader.uAlpha, 1f)
        GLES20.glUniform1f(shader.uFlash, p.flash)
        val c = game?.colorOf(p) ?: Rules.COLORS[p.color]
        GLES20.glUniform3f(shader.uTint, ((c shr 16) and 255) / 255f * light, ((c shr 8) and 255) / 255f * light, (c and 255) / 255f * light)
        bodyMesh.draw(shader)
        GLES20.glUniform3f(shader.uTint, light, light, light)
        detailMesh.draw(shader)
        // سلاحه بيده
        weaponMeshes.getOrNull(p.weapon)?.let { wm ->
            Matrix.translateM(model, 0, Game.GUN_OFFSET.x, Game.GUN_OFFSET.y, Game.GUN_OFFSET.z)
            Matrix.scaleM(model, 0, Game.GUN_SCALE, Game.GUN_SCALE, Game.GUN_SCALE)
            Matrix.multiplyMM(mvp, 0, vp, 0, model, 0)
            GLES20.glUniformMatrix4fv(shader.uMvp, 1, false, mvp, 0)
            GLES20.glUniformMatrix4fv(shader.uModel, 1, false, model, 0)
            GLES20.glUniform1f(shader.uFlash, 0f)
            wm.draw(shader)
        }
    }

    private fun shoot(g: Game, camPos: V3, fwd: V3, cp: Pose) {
        val ray = Ray(camPos, fwd.norm())
        var best = Rules.RANGE
        var target: RemotePlayer? = null
        for (p in g.players.values) {
            if (!p.hasPose || !p.alive || !p.anchored) continue
            val floor = game?.frame?.origin?.y ?: (p.world.y - 1.5f)
            val th = ray.hitSphere(p.world, if (p.model >= 0) 0.2f else 0.26f)
            val tb = if (p.model >= 0) ray.hitCapsule(p.world + V3(0f, -0.25f, 0f), V3(p.world.x, floor + 0.3f, p.world.z), 0.3f)
                     else ray.hitCapsule(p.world + V3(0f, -0.42f, 0f), p.world + V3(0f, -0.98f, 0f), 0.33f)
            val tt = listOfNotNull(th, tb).minOrNull() ?: continue
            if (tt < best) { best = tt; target = p }
        }
        val end = ray.at(best)
        // الطلقة تطلع من فوهة السلاح اللي بيدك
        val m = Weapons.of(g.weapon)?.muzzle ?: V3(0f, 0f, 0.3f)
        fpMatrix(cp, false)
        val o = FloatArray(4)
        Matrix.multiplyMV(o, 0, fpModel, 0, floatArrayOf(m.x, m.y, m.z, 1f), 0)
        g.afterShot(V3(o[0], o[1], o[2]), end, target)
    }

    private fun project(p: V3): Pair<Float, Float>? {
        val v = floatArrayOf(p.x, p.y, p.z, 1f); val o = FloatArray(4)
        Matrix.multiplyMV(o, 0, vp, 0, v, 0)
        if (o[3] <= 0.05f) return null
        val nx = o[0] / o[3]; val ny = o[1] / o[3]
        if (nx < -1.3f || nx > 1.3f || ny < -1.3f || ny > 1.3f) return null
        return ((nx + 1f) * 0.5f * width) to ((1f - ny) * 0.5f * height)
    }

    // ———————————————————————————— التثبيت

    fun resetFlow() {
        manualPlaced = false; yawOffset = 0f; stableFrames = 0; markerProgress = 0f; reticlePose = null; reticleValid = false
    }

    private fun findFloor(all: Collection<Plane>): Float? {
        var y: Float? = null
        for (p in all) {
            if (p.trackingState != TrackingState.TRACKING || p.subsumedBy != null) continue
            if (p.type != Plane.Type.HORIZONTAL_UPWARD_FACING) continue
            if (p.extentX * p.extentZ < 0.15f) continue
            val py = p.centerPose.ty()
            if (y == null || py < y) y = py
        }
        return y
    }

    private fun updateAnchorFlow(s: Session, frame: Frame, camPos: V3, fwd: V3, floorY: Float?) {
        if (mode == AnchorMode.MARKER) {
            ensureMarkerDb(s)
            var img: AugmentedImage? = null
            for (ai in s.getAllTrackables(AugmentedImage::class.java)) {
                if (ai.trackingState == TrackingState.TRACKING && ai.trackingMethod == AugmentedImage.TrackingMethod.FULL_TRACKING) { img = ai; break }
            }
            if (img == null) {
                stableFrames = (stableFrames - 2).coerceAtLeast(0)
                markerProgress = stableFrames / 25f
                reticleValid = false
                return
            }
            val cp = img.centerPose
            val up = cp.yAxis
            var pos = V3(cp.tx(), cp.ty(), cp.tz())
            val fwdDir: V3
            if (abs(up[1]) > 0.7f) {
                val zz = cp.zAxis
                fwdDir = V3(-zz[0], 0f, -zz[2])          // أعلى العلامة = الأمام
            } else {
                fwdDir = V3(up[0], 0f, up[2])             // علامة على الجدار: الأمام = باتجاه الغرفة
                pos = V3(pos.x, floorY ?: (camPos.y - 1.4f), pos.z)
            }
            setReticle(pos, yawOf(fwdDir))
            stableFrames++
            markerProgress = clamp01(stableFrames / 25f)
            if (stableFrames >= 25) confirm(s)
            return
        }

        // يدوي
        if (!manualPlaced) {
            reticleValid = false
            val hits = try { frame.hitTest(width / 2f, height / 2f) } catch (_: Exception) { emptyList() }
            for (h in hits) {
                val tr = h.trackable
                if (tr is Plane && tr.type == Plane.Type.HORIZONTAL_UPWARD_FACING && tr.isPoseInPolygon(h.hitPose)) {
                    baseYaw = camYaw
                    setReticle(V3(h.hitPose.tx(), h.hitPose.ty(), h.hitPose.tz()), baseYaw)
                    break
                }
            }
            if (placeRequested) { placeRequested = false; if (reticleValid) { manualPlaced = true; yawOffset = 0f } }
        } else {
            val rp = reticlePose
            if (rp != null) setReticle(V3(rp.tx(), rp.ty(), rp.tz()), baseYaw + yawOffset)
        }
        if (confirmRequested) { confirmRequested = false; if (manualPlaced && reticleValid) confirm(s) }
    }

    private fun setReticle(pos: V3, yaw: Float) {
        // Pose تدوير حول Y بزاوية yaw: كواتيرنيون (0, sin(a/2), 0, cos(a/2))
        val r = Math.toRadians(yaw.toDouble()) / 2.0
        reticlePose = Pose(floatArrayOf(pos.x, pos.y, pos.z), floatArrayOf(0f, sin(r).toFloat(), 0f, cos(r).toFloat()))
        reticleValid = true
    }

    private fun confirm(s: Session) {
        val rp = reticlePose ?: return
        anchor?.detach()
        anchor = try { s.createAnchor(rp) } catch (_: Exception) { null }
        if (anchor == null) return
        resetFlow()
        game?.sounds?.add(Sfx.Kind.ANCHOR)
        onAnchored?.invoke()
    }

    private fun ensureMarkerDb(s: Session) {
        if (dbConfigured) return
        dbConfigured = true
        try {
            val bmp = ctx.assets.open("ibra_marker.png").use { BitmapFactory.decodeStream(it) }
            val db = AugmentedImageDatabase(s)
            db.addImage("IBRA_MARKER", bmp, 0.20f)
            val cfg = s.config
            cfg.augmentedImageDatabase = db
            s.configure(cfg)
        } catch (e: Exception) {
            markerSupported = false
        }
    }

    private fun drawReticle(cam: V3) {
        val rp = reticlePose ?: return
        if (!reticleValid) return
        val c = V3(rp.tx(), rp.ty() + 0.005f, rp.tz())
        fx.ring(c, 0.25f, 0.02f, 0x26D9FF, 1f, cam, 28)
        val z = rp.zAxis
        val f = V3(z[0], 0f, z[2]).norm()           // +Z للـ Pose = اتجاه السهم
        val side = V3(f.z, 0f, -f.x)
        val tip = c + f * 0.45f
        fx.line(c - f * 0.15f, tip, 0.03f, 0xFFD233, 1f, cam)
        fx.line(tip, tip - f * 0.14f + side * 0.12f, 0.03f, 0xFFD233, 1f, cam)
        fx.line(tip, tip - f * 0.14f - side * 0.12f, 0.03f, 0xFFD233, 1f, cam)
    }

    /** إعداد جلسة ARCore المناسب للمكاتب. */
    companion object {
        fun configure(s: Session) {
            val cfg = Config(s).apply {
                planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
                focusMode = Config.FocusMode.AUTO
                lightEstimationMode = Config.LightEstimationMode.AMBIENT_INTENSITY
            }
            s.configure(cfg)
        }
    }
}
