package com.ibraprogram.lasertag

import android.os.SystemClock
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.random.Random

/** قواعد اللعبة — كلها بمكان واحد. */
object Rules {
    const val MAX_HP = 100
    const val DAMAGE = 25
    const val RESPAWN_MS = 3000L
    const val PROTECT_MS = 1500L
    const val ROUND_MS = 180_000L
    const val COUNTDOWN_MS = 3000L
    const val RANGE = 10f
    const val MAG = 12
    const val RELOAD_MS = 1500L
    const val FIRE_MS = 250L
    const val MAX_PLAYERS = 8
    const val SEND_MS = 80L

    val COLORS = intArrayOf(
        0xFFFF404C.toInt(), 0xFF26D9FF.toInt(), 0xFFB4FF3B.toInt(), 0xFFFFD233.toInt(),
        0xFFFF4DBF.toInt(), 0xFFFF8C26.toInt(), 0xFF9966FF.toInt(), 0xFFF2F2F2.toInt()
    )
    val COLOR_NAMES = arrayOf("أحمر", "سماوي", "ليموني", "أصفر", "وردي", "برتقالي", "بنفسجي", "أبيض")
}

enum class Phase(val code: Int) {
    LOBBY(0), COUNTDOWN(1), PLAYING(2), ENDED(3);

    companion object {
        fun of(c: Int): Phase = values().firstOrNull { it.code == c } ?: LOBBY
    }
}

class RemotePlayer(val id: String) {
    @Volatile var name = "?"
    @Volatile var color = 0
    @Volatile var shared = V3()
    @Volatile var sharedYaw = 0f
    @Volatile var hp = Rules.MAX_HP
    @Volatile var alive = true
    @Volatile var protectedNow = false
    @Volatile var anchored = false
    @Volatile var elims = 0
    @Volatile var tags = 0
    @Volatile var deaths = 0
    @Volatile var respawnLeft = 0
    @Volatile var lastSeen = SystemClock.elapsedRealtime()
    // للرسم (خيط الرسم فقط)
    var world = V3(); var worldYaw = 0f; var hasPose = false; var flash = 0f
}

/** رسالة تظهر بالشاشة. */
data class Toast(val text: String, val color: Int = 0xFFFFFFFF.toInt())

/** حدث مرئي للرسم: شعاع ليزر. */
data class LaserShot(val from: V3, val to: V3, val color: Int, val hit: Boolean, val local: Boolean)

/**
 * حالة اللعبة + الشبكة. الرسائل اللي توصل من الشبكة تنحط بطابور وتتنفذ على خيط الرسم بـ tick().
 */
class Game(val myId: String, var myName: String) {
    // ——— الغرفة ———
    @Volatile var code = ""
    @Volatile var isHost = false
    @Volatile var hostId = ""
    @Volatile var phase = Phase.LOBBY
    @Volatile var phaseEndsAt = 0L
    @Volatile var round = 0
    @Volatile var inRoom = false
    @Volatile var roomClosed = false

    // ——— أنا ———
    @Volatile var color = 0
    @Volatile var hp = Rules.MAX_HP
    @Volatile var alive = true
    @Volatile var respawnAt = 0L
    @Volatile var protectUntil = 0L
    @Volatile var elims = 0
    @Volatile var tags = 0
    @Volatile var deaths = 0
    @Volatile var ammo = Rules.MAG
    @Volatile var reloadEnd = 0L
    @Volatile var hurtSeq = 0
    @Volatile var hitSeq = 0
    @Volatile var hitKill = false
    private var nextFire = 0L

    // ——— الفضاء المشترك ———
    @Volatile var frame: SharedFrame? = null
    @Volatile var myShared = V3()
    @Volatile var mySharedYaw = 0f

    val players = ConcurrentHashMap<String, RemotePlayer>()
    val toasts = ConcurrentLinkedQueue<Toast>()
    val shots = ConcurrentLinkedQueue<LaserShot>()
    val sounds = ConcurrentLinkedQueue<Sfx.Kind>()
    private val inbox = ConcurrentLinkedQueue<Pair<String, ByteArray>>()

    var mqtt: Mqtt? = null
    private var lastSend = 0L
    private var lastRoomSend = 0L
    private var lastPhase = Phase.LOBBY

    val base get() = "ibraprogram/ibralt/v1/$code/"
    val now get() = SystemClock.elapsedRealtime()
    val reloading get() = reloadEnd > now
    val anchored get() = frame != null
    val timeLeftMs get() = (phaseEndsAt - now).coerceAtLeast(0L)
    val isProtected get() = now < protectUntil

    fun onNetMessage(topic: String, payload: ByteArray) { inbox.add(topic to payload) }

    // ——————————————————————————————— حلقة اللعب (خيط الرسم)

    fun tick() {
        while (true) {
            val (t, p) = inbox.poll() ?: break
            try { handle(t, p) } catch (_: Exception) {}
        }
        val n = now

        // الرجوع بعد الإقصاء
        if (!alive && n >= respawnAt) {
            alive = true; hp = Rules.MAX_HP
            protectUntil = n + Rules.PROTECT_MS
            sounds.add(Sfx.Kind.RESPAWN)
        }
        if (reloadEnd in 1..n) { reloadEnd = 0; ammo = Rules.MAG; sounds.add(Sfx.Kind.RELOADED) }

        // المضيف يدير الجولة
        if (isHost) {
            if (phase == Phase.COUNTDOWN && n >= phaseEndsAt) setPhase(Phase.PLAYING, Rules.ROUND_MS)
            else if (phase == Phase.PLAYING && n >= phaseEndsAt) setPhase(Phase.ENDED, 0)
            if (n - lastRoomSend > 1000) sendRoom()
        }

        if (phase != lastPhase) {
            if (phase == Phase.PLAYING) { sounds.add(Sfx.Kind.START); toasts.add(Toast("ابدأ! الجولة 3 دقائق", 0xFFB4FF3B.toInt())) }
            if (phase == Phase.ENDED) sounds.add(Sfx.Kind.END)
            lastPhase = phase
        }

        // حذف اللاعبين اللي انقطعوا
        val it = players.values.iterator()
        while (it.hasNext()) {
            val p = it.next()
            if (n - p.lastSeen > 6000) { it.remove(); toasts.add(Toast("طلع ${p.name}")) }
        }

        if (n - lastSend >= Rules.SEND_MS) { lastSend = n; sendState() }
    }

    private fun setPhase(p: Phase, durationMs: Long) {
        phase = p
        phaseEndsAt = now + durationMs
        sendRoom()
    }

    // ——————————————————————————————— أوامر المضيف

    fun hostStartRound() {
        if (!isHost) return
        round++
        mqtt?.publish(base + "ctrl", JSONObject().put("cmd", "reset").put("r", round).toString())
        resetForRound()
        setPhase(Phase.COUNTDOWN, Rules.COUNTDOWN_MS)
    }

    fun hostBackToLobby() {
        if (!isHost) return
        mqtt?.publish(base + "ctrl", JSONObject().put("cmd", "reset").put("r", round).toString())
        resetForRound()
        setPhase(Phase.LOBBY, 0)
    }

    private fun resetForRound() {
        hp = Rules.MAX_HP; alive = true; elims = 0; tags = 0; deaths = 0
        ammo = Rules.MAG; reloadEnd = 0; protectUntil = now + Rules.PROTECT_MS
    }

    // ——————————————————————————————— الرمي

    val canFire: Boolean get() = alive && anchored && (phase == Phase.PLAYING || phase == Phase.LOBBY)

    /** ترجع true إذا انطلقت طلقة. */
    fun tryFire(): Boolean {
        val n = now
        if (!canFire || n < nextFire || reloading) return false
        if (ammo <= 0) { sounds.add(Sfx.Kind.EMPTY); startReload(); return false }
        nextFire = n + Rules.FIRE_MS
        ammo--
        if (ammo <= 0) startReload()
        return true
    }

    fun startReload() {
        if (reloading || ammo == Rules.MAG) return
        reloadEnd = now + Rules.RELOAD_MS
        sounds.add(Sfx.Kind.RELOAD)
    }

    /** بعد الرمي: نعرض الشعاع للكل، وإذا أصاب لاعب نرسله طلب إصابة. */
    fun afterShot(fromWorld: V3, toWorld: V3, target: RemotePlayer?) {
        val f = frame ?: return
        shots.add(LaserShot(fromWorld, toWorld, Rules.COLORS[color], target != null, true))
        sounds.add(Sfx.Kind.LASER)
        val a = f.toShared(fromWorld); val b = f.toShared(toWorld)
        mqtt?.publish(base + "fx", JSONObject()
            .put("id", myId)
            .put("a", arr(a)).put("b", arr(b)).put("h", target != null).toString())
        if (target != null) {
            hitSeq++; hitKill = false
            if (phase == Phase.PLAYING)
                mqtt?.publish(base + "hit/" + target.id, JSONObject().put("from", myId).toString())
        }
    }

    // ——————————————————————————————— الإرسال

    private fun sendState() {
        val m = mqtt ?: return
        if (!m.connected || !inRoom) return
        val j = JSONObject()
            .put("n", myName).put("c", color)
            .put("p", arr(myShared)).put("y", r1(mySharedYaw))
            .put("hp", hp).put("al", alive).put("pr", isProtected).put("an", anchored)
            .put("k", elims).put("t", tags).put("d", deaths)
            .put("rs", if (alive) 0 else ((respawnAt - now) / 1000 + 1).toInt())
        m.publish(base + "p/" + myId, j.toString())
    }

    fun sendRoom() {
        lastRoomSend = now
        val j = JSONObject().put("host", myId).put("hn", myName).put("ph", phase.code)
            .put("left", timeLeftMs).put("r", round)
        mqtt?.publish(base + "room", j.toString(), retain = true)
    }

    // ——————————————————————————————— الاستقبال

    private fun handle(topic: String, payload: ByteArray) {
        if (!topic.startsWith(base)) return
        val sub = topic.substring(base.length)
        val text = String(payload, Charsets.UTF_8)

        when {
            sub == "room" -> {
                if (text.isEmpty()) { if (!isHost) roomClosed = true; return }
                val j = JSONObject(text)
                val h = j.getString("host")
                if (h == myId) return
                if (isHost) return // غرفة ثانية بنفس الكود — نتجاهل
                hostId = h
                phase = Phase.of(j.optInt("ph"))
                phaseEndsAt = now + j.optLong("left")
                round = j.optInt("r")
            }
            sub.startsWith("p/") -> {
                val id = sub.substring(2)
                if (id == myId) return
                val j = JSONObject(text)
                val p = players.getOrPut(id) {
                    RemotePlayer(id).also { np ->
                        np.name = j.optString("n", "?")
                        toasts.add(Toast("دخل ${np.name}", Rules.COLORS[j.optInt("c") % 8]))
                    }
                }
                p.name = j.optString("n", "?")
                p.color = j.optInt("c") % Rules.COLORS.size
                val a = j.getJSONArray("p")
                p.shared = V3(a.getDouble(0).toFloat(), a.getDouble(1).toFloat(), a.getDouble(2).toFloat())
                p.sharedYaw = j.optDouble("y").toFloat()
                val newHp = j.optInt("hp")
                if (newHp < p.hp) p.flash = 1f
                p.hp = newHp
                p.alive = j.optBoolean("al", true)
                p.protectedNow = j.optBoolean("pr")
                p.anchored = j.optBoolean("an")
                p.elims = j.optInt("k"); p.tags = j.optInt("t"); p.deaths = j.optInt("d")
                p.respawnLeft = j.optInt("rs")
                p.lastSeen = now
            }
            sub == "hit/$myId" -> onHitRequest(JSONObject(text).getString("from"))
            sub == "ev" -> {
                val j = JSONObject(text)
                val from = j.getString("from"); val to = j.getString("to"); val elim = j.optBoolean("e")
                if (from == myId) {
                    tags++
                    val vn = players[to]?.name ?: "؟"
                    if (elim) { elims++; hitKill = true; hitSeq++; toasts.add(Toast("أقصيت $vn!", 0xFFFFD233.toInt())); sounds.add(Sfx.Kind.ELIMINATION) }
                    else toasts.add(Toast("أصبت $vn"))
                } else if (elim && to != myId) {
                    toasts.add(Toast("${players[from]?.name ?: "؟"} أقصى ${players[to]?.name ?: "؟"}", 0x99FFFFFF.toInt()))
                }
            }
            sub == "fx" -> {
                val j = JSONObject(text)
                val id = j.getString("id")
                if (id == myId) return
                val f = frame ?: return
                val p = players[id] ?: return
                val a = j.getJSONArray("a"); val b = j.getJSONArray("b")
                val from = if (p.hasPose) gunPoint(p) else f.fromShared(v(a))
                shots.add(LaserShot(from, f.fromShared(v(b)), Rules.COLORS[p.color], j.optBoolean("h"), false))
                sounds.add(Sfx.Kind.LASER_FAR)
            }
            sub == "ctrl" -> {
                val j = JSONObject(text)
                if (j.optString("cmd") == "reset") resetForRound()
            }
            sub == "bye" -> {
                val id = text
                val p = players.remove(id)
                if (p != null) toasts.add(Toast("طلع ${p.name}"))
                if (id == hostId && !isHost) {
                    roomClosed = true
                    mqtt?.publish(base + "room", ByteArray(0), retain = true) // نمسح الغرفة القديمة
                }
            }
        }
    }

    private fun onHitRequest(from: String) {
        if (phase != Phase.PLAYING || !alive || isProtected || from == myId) return
        hp = (hp - Rules.DAMAGE).coerceAtLeast(0)
        val shooter = players[from]?.name ?: "؟"
        val elim = hp <= 0
        if (elim) {
            alive = false; deaths++
            respawnAt = now + Rules.RESPAWN_MS
            toasts.add(Toast("أقصاك $shooter", 0xFFFF404C.toInt()))
            sounds.add(Sfx.Kind.ELIMINATED)
        } else {
            toasts.add(Toast("أصابك $shooter", 0xFFFF8C8C.toInt()))
            sounds.add(Sfx.Kind.HURT)
        }
        hurtSeq++
        mqtt?.publish(base + "ev", JSONObject().put("from", from).put("to", myId).put("e", elim).toString())
        sendState()
    }

    fun gunPoint(p: RemotePlayer): V3 = p.world + rotY(V3(0.18f, -0.12f, 0.36f), p.worldYaw)

    fun pickColor() {
        val used = players.values.map { it.color }.toSet()
        color = (0 until Rules.COLORS.size).firstOrNull { it !in used } ?: Random.nextInt(Rules.COLORS.size)
    }

    private fun arr(p: V3) = org.json.JSONArray().put(r3(p.x)).put(r3(p.y)).put(r3(p.z))
    private fun v(a: org.json.JSONArray) = V3(a.getDouble(0).toFloat(), a.getDouble(1).toFloat(), a.getDouble(2).toFloat())
    private fun r3(f: Float) = Math.round(f * 1000.0) / 1000.0
    private fun r1(f: Float) = Math.round(f * 10.0) / 10.0
}
