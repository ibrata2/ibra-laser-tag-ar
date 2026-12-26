package com.ibraprogram.lasertag

import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** قواعد اللعبة — كلها بمكان واحد. كل الأسلحة نفس الضرر. */
object Rules {
    const val MAX_HP = 100
    const val DAMAGE = 25
    const val RESPAWN_MS = 3000L
    const val PROTECT_MS = 1500L
    const val ROUND_MS = 180_000L
    const val COUNTDOWN_MS = 3000L
    const val RANGE = 10f
    const val MAG = 12
    const val START_RESERVE = 36
    const val RELOAD_MS = 1500L
    const val FIRE_MS = 250L
    const val MAX_PLAYERS = 16
    const val SEND_MS = 80L

    // الرصيد والمتجر (الحايط)
    const val START_COINS = 100
    const val TAG_COINS = 25
    const val ELIM_COINS = 75
    const val PRICE_AMMO = 100; const val AMMO_PACK = 60
    const val PRICE_ARMOR = 150; const val ARMOR_PACK = 50
    const val PRICE_HEAL = 120
    const val SHOP_RADIUS = 1.4f

    // الأغراض على الأرض
    const val ITEM_RESPAWN_MS = 12000L
    const val PICK_RADIUS = 0.55f
    const val AREA_R = 2.6f
    const val FLOOR_AMMO = 24

    val COLORS = intArrayOf(
        0xFFFF404C.toInt(), 0xFF26D9FF.toInt(), 0xFFB4FF3B.toInt(), 0xFFFFD233.toInt(),
        0xFFFF4DBF.toInt(), 0xFFFF8C26.toInt(), 0xFF9966FF.toInt(), 0xFFF2F2F2.toInt(),
        0xFF00FFB3.toInt(), 0xFFFF6E6E.toInt(), 0xFF6EA8FF.toInt(), 0xFFFFF27A.toInt(),
        0xFFC77DFF.toInt(), 0xFF7CFF7C.toInt(), 0xFFFFB86B.toInt(), 0xFF9AE6FF.toInt()
    )
    val TEAM_COLORS = intArrayOf(0xFFFF404C.toInt(), 0xFF2E9BFF.toInt())
    val TEAM_NAMES = arrayOf("الفريق الأحمر", "الفريق الأزرق")
    val BOT_NAMES = arrayOf("صقر", "نمر", "برق", "ذيب", "عاصفة", "نسر", "رعد", "فهد")

    // شخصيات مكتبة IBRA-3D-LIBRARY (ناس + زومبي)
    val CHARS = arrayOf("C01", "C02", "C03", "C04", "C05", "C06", "Z01", "Z02", "Z04", "Z05", "Z06", "Z07", "Z08", "Z09", "Z10")
    val PEOPLE = 0..5
    val ZOMBIES = 6..14
    const val PERSON_H = 1.75f
    const val ZOMBIE_H = 1.72f
    const val PERSON_HEAD = 1.6f
    const val ZOMBIE_HEAD = 1.55f
    const val MOVE_SPEED = 1.6f      // سرعة الجويستك (متر/ثانية)
    const val MOVE_LIMIT = 6f
    const val DASH = 1.1f
    const val DASH_MS = 1800L
}

enum class Phase(val code: Int) {
    LOBBY(0), COUNTDOWN(1), PLAYING(2), ENDED(3);

    companion object {
        fun of(c: Int): Phase = values().firstOrNull { it.code == c } ?: LOBBY
    }
}

/** غرض على الأرض: 0 ذخيرة، 1 صحة، 2 سلاح. الموقع بالفضاء المشترك. */
data class Item(val id: Int, val type: Int, val weapon: Int, val x: Float, val z: Float)

class RemotePlayer(val id: String) {
    @Volatile var name = "?"
    @Volatile var color = 0
    @Volatile var team = 0
    @Volatile var weapon = -1
    @Volatile var shared = V3()
    @Volatile var sharedYaw = 0f
    @Volatile var hp = Rules.MAX_HP
    @Volatile var armor = 0
    @Volatile var alive = true
    @Volatile var protectedNow = false
    @Volatile var anchored = false
    @Volatile var elims = 0
    @Volatile var tags = 0
    @Volatile var deaths = 0
    @Volatile var respawnLeft = 0
    @Volatile var lastSeen = SystemClock.elapsedRealtime()
    @Volatile var isBot = false
    @Volatile var model = -1          // -1 = روبوت، غير ذلك = شخصية من Rules.CHARS
    @Volatile var zombie = false
    // للأنميشن (خيط الرسم فقط)
    var prevWorld = V3(); var moveAmt = 0f; var deadSince = 0L
    // للرسم (خيط الرسم فقط)
    var world = V3(); var worldYaw = 0f; var hasPose = false; var flash = 0f
}

/** عقل الروبوت باللعب الفردي. */
class Bot(val p: RemotePlayer) {
    var target = V3()
    var nextShot = 0L
    var respawnAt = 0L
    var protectUntil = 0L
}

data class Toast(val text: String, val color: Int = 0xFFFFFFFF.toInt())

/** شعاع/طلقة للرسم. style: 0 سهم، 1 رصاصة، 2 ليزر. */
data class LaserShot(val from: V3, val to: V3, val color: Int, val hit: Boolean, val local: Boolean, val style: Int = 2)

/**
 * حالة اللعبة + الشبكة. رسائل الشبكة تنحط بطابور وتتنفذ على خيط الرسم بـ tick().
 * اللعب الفردي (offline) يشتغل بنفس المنطق بدون شبكة، والروبوتات تنحسب لاعبين.
 */
class Game(val myId: String, var myName: String) {
    // ——— الغرفة ———
    @Volatile var code = ""
    @Volatile var offline = false
    @Volatile var isHost = false
    @Volatile var hostId = ""
    @Volatile var phase = Phase.LOBBY
    @Volatile var phaseEndsAt = 0L
    @Volatile var round = 0
    @Volatile var inRoom = false
    @Volatile var roomClosed = false
    @Volatile var teamsMode = false          // false = ضد الكل، true = فريقين
    @Volatile var floorWeapons = false       // false = سلاحك معك، true = الأسلحة على الأرض
    @Volatile var botCount = 4
    @Volatile var zombies = true             // خصوم اللعب الفردي: زومبي أو ناس
    // الحركة بالجويستك (إزاحة افتراضية بالفضاء المشترك)
    @Volatile var joyX = 0f
    @Volatile var joyY = 0f
    @Volatile var moveOffset = V3()
    @Volatile var dashRequested = false
    @Volatile var dashReadyAt = 0L
    @Volatile var shop: V3? = null           // متجر الحايط (بالفضاء المشترك)
    @Volatile var shopYaw = 0f
    val items = ConcurrentHashMap<Int, Item>()
    private val teams = ConcurrentHashMap<String, Int>()
    private var itemSeq = 1
    private val respawnQueue = ArrayList<Pair<Long, Int>>() // (وقت الرجوع، نوع الغرض)

    // ——— أنا ———
    @Volatile var color = 0
    @Volatile var team = 0
    @Volatile var chosenWeapon = 4
    @Volatile var weapon = 4
    @Volatile var hp = Rules.MAX_HP
    @Volatile var armor = 0
    @Volatile var coins = Rules.START_COINS
    @Volatile var alive = true
    @Volatile var respawnAt = 0L
    @Volatile var protectUntil = 0L
    @Volatile var elims = 0
    @Volatile var tags = 0
    @Volatile var deaths = 0
    @Volatile var ammo = Rules.MAG
    @Volatile var reserve = 999
    @Volatile var reloadEnd = 0L
    @Volatile var hurtSeq = 0
    @Volatile var hitSeq = 0
    @Volatile var hitKill = false
    @Volatile var shotSeq = 0
    private var nextFire = 0L
    private var lastHint = 0L
    private val lastTake = HashMap<Int, Long>()

    // ——— الفضاء المشترك ———
    @Volatile var frame: SharedFrame? = null
    @Volatile var myShared = V3()
    @Volatile var mySharedYaw = 0f
    @Volatile var camWorld = V3()

    val players = ConcurrentHashMap<String, RemotePlayer>()
    private val bots = ConcurrentHashMap<String, Bot>()
    val toasts = ConcurrentLinkedQueue<Toast>()
    val shots = ConcurrentLinkedQueue<LaserShot>()
    val sounds = ConcurrentLinkedQueue<Sfx.Kind>()
    private val inbox = ConcurrentLinkedQueue<Pair<String, ByteArray>>()

    var mqtt: Mqtt? = null
    private var lastSend = 0L
    private var lastRoomSend = 0L
    private var lastPhase = Phase.LOBBY
    private var lastTick = 0L

    val base get() = "ibraprogram/ibralt/v1/$code/"
    val now get() = SystemClock.elapsedRealtime()
    val reloading get() = reloadEnd > now
    val anchored get() = frame != null
    val timeLeftMs get() = (phaseEndsAt - now).coerceAtLeast(0L)
    val isProtected get() = now < protectUntil
    val myColor get() = if (teamsMode) Rules.TEAM_COLORS[team] else Rules.COLORS[color % Rules.COLORS.size]
    fun colorOf(p: RemotePlayer) = if (teamsMode) Rules.TEAM_COLORS[p.team] else Rules.COLORS[p.color % Rules.COLORS.size]
    val nearShop: Boolean get() {
        val s = shop ?: return false
        return anchored && hypot((myShared.x - s.x).toDouble(), (myShared.z - s.z).toDouble()) < Rules.SHOP_RADIUS
    }

    fun onNetMessage(topic: String, payload: ByteArray) { inbox.add(topic to payload) }

    // ——————————————————————————————— حلقة اللعب (خيط الرسم)

    fun tick() {
        while (true) {
            val (t, p) = inbox.poll() ?: break
            try { handle(t, p) } catch (_: Exception) {}
        }
        val n = now
        val dt = if (lastTick == 0L) 0.016f else ((n - lastTick) / 1000f).coerceIn(0.001f, 0.1f)
        lastTick = n

        if (!alive && n >= respawnAt) {
            alive = true; hp = Rules.MAX_HP
            protectUntil = n + Rules.PROTECT_MS
            sounds.add(Sfx.Kind.RESPAWN)
        }
        if (reloadEnd in 1..n) {
            reloadEnd = 0
            val take = minOf(Rules.MAG - ammo, reserve)
            ammo += take; reserve -= take
            sounds.add(Sfx.Kind.RELOADED)
        }

        if (isHost) {
            if (phase == Phase.COUNTDOWN && n >= phaseEndsAt) { setPhase(Phase.PLAYING, Rules.ROUND_MS); spawnInitialItems() }
            else if (phase == Phase.PLAYING && n >= phaseEndsAt) { setPhase(Phase.ENDED, 0); items.clear(); respawnQueue.clear() }
            if (phase == Phase.PLAYING) {
                val due = respawnQueue.filter { it.first <= n }
                if (due.isNotEmpty()) { respawnQueue.removeAll(due.toSet()); due.forEach { spawnItem(it.second) }; sendRoom() }
            }
            if (teamsMode) assignTeams()
            if (!offline && n - lastRoomSend > 1000) sendRoom()
        }
        if (offline) tickBots(dt)

        // التقاط الأغراض بالمشي عليها
        if (anchored && alive && phase == Phase.PLAYING) {
            for (it in items.values) {
                if (hypot((myShared.x - it.x).toDouble(), (myShared.z - it.z).toDouble()) > Rules.PICK_RADIUS) continue
                val last = lastTake[it.id] ?: 0L
                if (n - last < 900) continue
                lastTake[it.id] = n
                if (isHost) hostTake(it.id, myId)
                else mqtt?.publish(base + "take", JSONObject().put("id", it.id).put("by", myId).toString())
            }
        }

        if (phase != lastPhase) {
            if (phase == Phase.PLAYING) { sounds.add(Sfx.Kind.START); toasts.add(Toast("ابدأ! الجولة 3 دقائق", 0xFFB4FF3B.toInt())) }
            if (phase == Phase.ENDED) sounds.add(Sfx.Kind.END)
            if (phase == Phase.LOBBY) resetLobby()
            lastPhase = phase
        }

        if (!offline) {
            val it = players.values.iterator()
            while (it.hasNext()) {
                val p = it.next()
                if (n - p.lastSeen > 6000) { it.remove(); toasts.add(Toast("طلع ${p.name}")) }
            }
            if (n - lastSend >= Rules.SEND_MS) { lastSend = n; sendState() }
        }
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
        if (shop == null) shop = V3(0f, 1.2f, 0f)
        items.clear(); respawnQueue.clear()
        mqtt?.publish(base + "ctrl", JSONObject().put("cmd", "reset").put("r", round).toString())
        resetForRound()
        if (offline) spawnBots()
        setPhase(Phase.COUNTDOWN, Rules.COUNTDOWN_MS)
    }

    fun hostBackToLobby() {
        if (!isHost) return
        items.clear(); respawnQueue.clear()
        mqtt?.publish(base + "ctrl", JSONObject().put("cmd", "lobby").toString())
        if (offline) { players.clear(); bots.clear() }
        setPhase(Phase.LOBBY, 0)
        resetLobby()
    }

    fun hostSetModes(teams: Boolean, floor: Boolean) {
        if (!isHost || phase != Phase.LOBBY) return
        teamsMode = teams; floorWeapons = floor
        if (teams) assignTeams()
        sendRoom()
    }

    fun placeShop(shared: V3, yaw: Float) {
        if (!isHost) return
        shop = shared; shopYaw = yaw
        sendRoom()
        toasts.add(Toast("انحط متجر الحايط هنا", 0xFFFFD233.toInt()))
        sounds.add(Sfx.Kind.BUY)
    }

    private fun assignTeams() {
        val ids = ArrayList<String>(); ids.add(myId); ids.addAll(players.keys)
        teams.keys.retainAll(ids.toSet())
        var changed = false
        for (id in ids) {
            if (teams.containsKey(id)) continue
            val red = teams.values.count { it == 0 }; val blue = teams.values.count { it == 1 }
            teams[id] = if (red <= blue) 0 else 1
            changed = true
        }
        team = teams[myId] ?: 0
        for ((id, p) in players) p.team = teams[id] ?: p.team
        if (changed && !offline) sendRoom()
    }

    /** يبدّل فريقي (المضيف يقرر). */
    fun switchTeam() {
        if (!teamsMode || phase != Phase.LOBBY) return
        if (isHost) { teams[myId] = 1 - team; team = 1 - team; sendRoom() }
        else mqtt?.publish(base + "swap", myId)
    }

    // ——————————————————————————————— الأغراض على الأرض (المضيف)

    private fun spawnInitialItems() {
        items.clear()
        val kinds = if (floorWeapons) listOf(2, 2, 2, 2, 0, 0, 1) else listOf(0, 0, 0, 1, 1)
        kinds.forEach { spawnItem(it) }
        sendRoom()
    }

    private fun spawnItem(type: Int) {
        var best: Pair<Float, Float>? = null
        for (tries in 0 until 20) {
            val a = Random.nextFloat() * 6.2832f
            val r = 0.7f + Random.nextFloat() * (Rules.AREA_R - 0.7f)
            val x = cos(a) * r; val z = sin(a) * r
            if (items.values.all { hypot((it.x - x).toDouble(), (it.z - z).toDouble()) > 0.7 }) { best = x to z; break }
            if (best == null) best = x to z
        }
        val (x, z) = best!!
        val id = itemSeq++
        items[id] = Item(id, type, if (type == 2) Random.nextInt(Weapons.ALL.size) else -1, x, z)
    }

    private fun hostTake(id: Int, by: String) {
        val it = items.remove(id) ?: return
        respawnQueue.add((now + Rules.ITEM_RESPAWN_MS) to it.type)
        if (by == myId) applyPickup(it.type, it.weapon)
        else if (!offline) mqtt?.publish(base + "ev", JSONObject().put("t", "got").put("to", by).put("it", it.type).put("w", it.weapon).toString())
        sendRoom()
    }

    private fun applyPickup(type: Int, w: Int) {
        when (type) {
            0 -> { reserve += Rules.FLOOR_AMMO; toasts.add(Toast("+${Rules.FLOOR_AMMO} طلقة", 0xFFFFD233.toInt())) }
            1 -> { hp = minOf(Rules.MAX_HP, hp + 50); toasts.add(Toast("+50 صحة", 0xFFB4FF3B.toInt())) }
            2 -> {
                val had = weapon >= 0
                weapon = w
                if (!had) { ammo = Rules.MAG; reserve += Rules.MAG } else reserve += Rules.MAG
                toasts.add(Toast("لكيت: ${Weapons.of(w)?.name ?: "سلاح"}", 0xFF26D9FF.toInt()))
            }
        }
        sounds.add(Sfx.Kind.PICKUP)
    }

    // ——————————————————————————————— المتجر

    /** kind: 0 ذخيرة، 1 درع، 2 صحة. */
    fun buy(kind: Int): Boolean {
        if (!nearShop || phase == Phase.ENDED) return false
        val price = when (kind) { 0 -> Rules.PRICE_AMMO; 1 -> Rules.PRICE_ARMOR; else -> Rules.PRICE_HEAL }
        if (coins < price) { toasts.add(Toast("رصيدك ما يكفي", 0xFFFF404C.toInt())); sounds.add(Sfx.Kind.EMPTY); return false }
        if (kind == 2 && hp >= Rules.MAX_HP) { toasts.add(Toast("صحتك كاملة")); return false }
        if (kind == 1 && armor >= 100) { toasts.add(Toast("الدرع كامل")); return false }
        coins -= price
        when (kind) {
            0 -> { reserve += Rules.AMMO_PACK; toasts.add(Toast("اشتريت ${Rules.AMMO_PACK} طلقة", 0xFFFFD233.toInt())) }
            1 -> { armor = minOf(100, armor + Rules.ARMOR_PACK); toasts.add(Toast("اشتريت درع", 0xFF26D9FF.toInt())) }
            2 -> { hp = Rules.MAX_HP; toasts.add(Toast("رجعت صحتك كاملة", 0xFFB4FF3B.toInt())) }
        }
        sounds.add(Sfx.Kind.BUY)
        return true
    }

    // ——————————————————————————————— التصفير

    fun resetLobby() {
        hp = Rules.MAX_HP; alive = true; armor = 0
        weapon = chosenWeapon; ammo = Rules.MAG; reserve = 999; reloadEnd = 0
    }

    private fun resetForRound() {
        hp = Rules.MAX_HP; alive = true; elims = 0; tags = 0; deaths = 0; armor = 0
        moveOffset = V3()
        coins = Rules.START_COINS; reloadEnd = 0; protectUntil = now + Rules.PROTECT_MS
        if (floorWeapons) { weapon = -1; ammo = 0; reserve = 0 }
        else { weapon = chosenWeapon; ammo = Rules.MAG; reserve = Rules.START_RESERVE }
    }

    fun chooseWeapon(id: Int) {
        chosenWeapon = id
        if (phase == Phase.LOBBY || (!floorWeapons && weapon >= 0)) weapon = id
    }

    // ——————————————————————————————— الرمي

    val canFire: Boolean get() = alive && anchored && weapon >= 0 && (phase == Phase.PLAYING || phase == Phase.LOBBY)

    fun tryFire(): Boolean {
        val n = now
        if (!alive || !anchored || !(phase == Phase.PLAYING || phase == Phase.LOBBY)) return false
        if (weapon < 0) { hint("ما عندك سلاح — دوّر عليه بالأرض"); return false }
        if (n < nextFire || reloading) return false
        if (ammo <= 0) {
            if (reserve > 0) startReload()
            else { sounds.add(Sfx.Kind.EMPTY); hint("خلصت الطلقات — لمّ من الأرض أو اشتري من الحايط") }
            return false
        }
        nextFire = n + Rules.FIRE_MS
        ammo--
        shotSeq++
        if (ammo <= 0 && reserve > 0) startReload()
        return true
    }

    private fun hint(s: String) {
        if (now - lastHint > 1500) { lastHint = now; toasts.add(Toast(s, 0xFFFFD233.toInt())) }
    }

    fun startReload() {
        if (reloading || ammo == Rules.MAG || reserve <= 0) return
        reloadEnd = now + Rules.RELOAD_MS
        sounds.add(Sfx.Kind.RELOAD)
    }

    fun shotSound(w: Int, far: Boolean): Sfx.Kind = when (Weapons.of(w)?.era ?: 2) {
        0 -> if (far) Sfx.Kind.SHOT_OLD_FAR else Sfx.Kind.SHOT_OLD
        1 -> if (far) Sfx.Kind.SHOT_MODERN_FAR else Sfx.Kind.SHOT_MODERN
        else -> if (far) Sfx.Kind.LASER_FAR else Sfx.Kind.LASER
    }

    fun isEnemy(p: RemotePlayer) = !teamsMode || p.team != team

    /** بعد الرمي: نعرض الطلقة للكل، وإذا أصابت لاعب نرسله طلب إصابة. */
    fun afterShot(fromWorld: V3, toWorld: V3, target: RemotePlayer?) {
        val f = frame ?: return
        val w = Weapons.of(weapon)
        val hit = target != null && isEnemy(target)
        shots.add(LaserShot(fromWorld, toWorld, if ((w?.style ?: 2) == 2) myColor else (w?.color ?: myColor), target != null, true, w?.style ?: 2))
        sounds.add(shotSound(weapon, false))
        if (!offline) {
            mqtt?.publish(base + "fx", JSONObject()
                .put("id", myId).put("a", arr(f.toShared(fromWorld))).put("b", arr(f.toShared(toWorld))).put("h", target != null).toString())
        }
        if (target != null && hit) {
            hitSeq++; hitKill = false
            if (phase == Phase.PLAYING) {
                if (target.isBot) damageBot(target)
                else mqtt?.publish(base + "hit/" + target.id, JSONObject().put("from", myId).toString())
            }
        }
    }

    // ——————————————————————————————— الروبوتات (لعب فردي)

    private fun spawnBots() {
        players.clear(); bots.clear()
        for (i in 0 until botCount) {
            val p = RemotePlayer("bot$i").apply {
                isBot = true; anchored = true; zombie = zombies; color = (i + 1) % Rules.COLORS.size
                if (zombies) {
                    name = "زومبي ${i + 1}"; weapon = -1
                    model = Rules.ZOMBIES.first + i % (Rules.ZOMBIES.last - Rules.ZOMBIES.first + 1)
                    shared = edgeSpot(Rules.ZOMBIE_HEAD)
                } else {
                    name = Rules.BOT_NAMES[i % Rules.BOT_NAMES.size]; weapon = Random.nextInt(Weapons.ALL.size)
                    model = Rules.PEOPLE.first + i % (Rules.PEOPLE.last - Rules.PEOPLE.first + 1)
                    shared = randomSpot(Rules.PERSON_HEAD)
                }
            }
            players[p.id] = p
            bots[p.id] = Bot(p).apply { target = randomSpot(p.shared.y); nextShot = now + 2500 + Random.nextLong(2000) }
        }
    }

    /** مكان بعيد على طرف الساحة (يطلع منه الزومبي). */
    private fun edgeSpot(y: Float): V3 {
        val a = Random.nextFloat() * 6.2832f
        val r = Rules.AREA_R + 0.5f + Random.nextFloat() * 1.2f
        return V3(myShared.x + cos(a) * r, y, myShared.z + sin(a) * r)
    }

    private fun randomSpot(y: Float): V3 {
        val a = Random.nextFloat() * 6.2832f
        val r = 0.8f + Random.nextFloat() * (Rules.AREA_R - 0.8f)
        return V3(cos(a) * r, y, sin(a) * r)
    }

    private fun tickBots(dt: Float) {
        val n = now
        val f = frame
        for (b in bots.values) {
            val p = b.p
            val headY = if (p.zombie) Rules.ZOMBIE_HEAD else Rules.PERSON_HEAD
            if (!p.alive) {
                p.respawnLeft = ((b.respawnAt - n) / 1000 + 1).toInt().coerceAtLeast(0)
                if (n >= b.respawnAt) {
                    p.alive = true; p.hp = Rules.MAX_HP
                    p.shared = if (p.zombie) edgeSpot(headY) else randomSpot(headY)
                    b.protectUntil = n + Rules.PROTECT_MS
                }
                continue
            }
            p.protectedNow = n < b.protectUntil
            val toMe = myShared - p.shared
            val meDist = hypot(toMe.x.toDouble(), toMe.z.toDouble()).toFloat()

            if (p.zombie) {
                // الزومبي يمشي عليك ويضربك من قريب
                val speed = 0.42f + (p.color % 3) * 0.09f
                if (anchored && meDist > 0.7f && phase != Phase.ENDED) {
                    val step = minOf(meDist - 0.6f, speed * dt)
                    p.shared = p.shared + V3(toMe.x / meDist * step, 0f, toMe.z / meDist * step)
                }
                p.shared = V3(p.shared.x, headY, p.shared.z)
                p.sharedYaw = yawOf(V3(toMe.x, 0f, toMe.z))
                if (phase == Phase.PLAYING && anchored && alive && meDist < 0.95f && n >= b.nextShot) {
                    b.nextShot = n + 1200 + Random.nextLong(500)
                    sounds.add(Sfx.Kind.ZOMBIE)
                    if (!isProtected) onHitRequest(p.id)
                }
                continue
            }

            // الناس: يمشون لنقاط عشوائية ويرمون عليك
            val d = b.target - p.shared
            val dist = hypot(d.x.toDouble(), d.z.toDouble()).toFloat()
            if (dist < 0.2f) b.target = randomSpot(headY)
            else {
                val step = minOf(dist, 0.55f * dt)
                p.shared = p.shared + V3(d.x / dist * step, 0f, d.z / dist * step)
            }
            p.shared = V3(p.shared.x, headY, p.shared.z)
            p.sharedYaw = if (anchored) yawOf(V3(toMe.x, 0f, toMe.z)) else yawOf(V3(d.x, 0f, d.z))

            if (phase == Phase.PLAYING && anchored && alive && f != null && n >= b.nextShot && meDist < 8f) {
                b.nextShot = n + 1100 + Random.nextLong(1300)
                val chance = (0.42f - meDist * 0.03f).coerceIn(0.12f, 0.4f)
                val hit = Random.nextFloat() < chance && !isProtected
                val wp = Weapons.of(p.weapon)
                val from = f.fromShared(p.shared + rotY(BOT_GUN + (wp?.muzzle ?: V3(0f, 0f, 0.3f)) * GUN_SCALE, p.sharedYaw))
                val target = if (hit) camWorld + V3(0f, -0.15f, 0f)
                    else camWorld + V3((Random.nextFloat() - 0.5f) * 0.9f, (Random.nextFloat() - 0.3f) * 0.6f, (Random.nextFloat() - 0.5f) * 0.9f)
                shots.add(LaserShot(from, target, if ((wp?.style ?: 2) == 2) colorOf(p) else (wp?.color ?: colorOf(p)), hit, false, wp?.style ?: 2))
                sounds.add(shotSound(p.weapon, true))
                if (hit) onHitRequest(p.id)
            }
        }
    }

    /** الحركة بالجويستك + التفادي. ينادى من خيط الرسم. camYawShared = اتجاه نظري بالفضاء المشترك. */
    fun applyMovement(dt: Float, camYawShared: Float) {
        if (!anchored || !alive || phase == Phase.ENDED) { dashRequested = false; return }
        val fwd = rotY(V3(0f, 0f, 1f), camYawShared)
        val right = rotY(fwd, -90f)
        var mv = fwd * joyY + right * joyX
        if (mv.len() > 1f) mv = mv.norm()
        var o = moveOffset + mv * (Rules.MOVE_SPEED * dt)
        if (dashRequested) {
            dashRequested = false
            if (now >= dashReadyAt) {
                dashReadyAt = now + Rules.DASH_MS
                val dir = if (mv.len() > 0.1f) mv.norm() else fwd * -1f
                o = o + dir * Rules.DASH
                protectUntil = maxOf(protectUntil, now + 350)
                sounds.add(Sfx.Kind.DASH)
            }
        }
        val l = hypot(o.x.toDouble(), o.z.toDouble()).toFloat()
        if (l > Rules.MOVE_LIMIT) o = V3(o.x / l * Rules.MOVE_LIMIT, 0f, o.z / l * Rules.MOVE_LIMIT)
        moveOffset = V3(o.x, 0f, o.z)
    }

    private fun damageBot(p: RemotePlayer) {
        val b = bots[p.id] ?: return
        if (!p.alive || now < b.protectUntil) return
        p.hp = (p.hp - Rules.DAMAGE).coerceAtLeast(0)
        p.flash = 1f
        tags++; coins += Rules.TAG_COINS
        if (p.hp <= 0) {
            p.alive = false; p.deaths++
            b.respawnAt = now + Rules.RESPAWN_MS
            elims++; coins += Rules.ELIM_COINS
            hitKill = true; hitSeq++
            toasts.add(Toast("أقصيت ${p.name}!", 0xFFFFD233.toInt())); sounds.add(Sfx.Kind.ELIMINATION)
        } else toasts.add(Toast("أصبت ${p.name}"))
    }

    // ——————————————————————————————— الإرسال

    private fun sendState() {
        val m = mqtt ?: return
        if (!m.connected || !inRoom) return
        val j = JSONObject()
            .put("n", myName).put("c", color).put("w", weapon)
            .put("p", arr(myShared)).put("y", r1(mySharedYaw))
            .put("hp", hp).put("ar", armor).put("al", alive).put("pr", isProtected).put("an", anchored)
            .put("k", elims).put("t", tags).put("d", deaths)
            .put("rs", if (alive) 0 else ((respawnAt - now) / 1000 + 1).toInt())
        m.publish(base + "p/" + myId, j.toString())
    }

    fun sendRoom() {
        lastRoomSend = now
        if (offline) return
        val it = JSONArray()
        for (i in items.values) it.put(JSONArray().put(i.id).put(i.type).put(i.weapon).put(r3(i.x)).put(r3(i.z)))
        val tm = JSONObject(); for ((k, v) in teams) tm.put(k, v)
        val j = JSONObject().put("host", myId).put("hn", myName).put("ph", phase.code)
            .put("left", timeLeftMs).put("r", round)
            .put("mm", if (teamsMode) 1 else 0).put("wm", if (floorWeapons) 1 else 0)
            .put("it", it).put("tm", tm)
        shop?.let { j.put("shop", arr(it).put(r1(shopYaw))) }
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
                if (h == myId || isHost) return
                hostId = h
                phase = Phase.of(j.optInt("ph"))
                phaseEndsAt = now + j.optLong("left")
                round = j.optInt("r")
                teamsMode = j.optInt("mm") == 1
                floorWeapons = j.optInt("wm") == 1
                val sa = j.optJSONArray("shop")
                shop = sa?.let { v(it) }
                if (sa != null && sa.length() > 3) shopYaw = sa.getDouble(3).toFloat()
                val ia = j.optJSONArray("it")
                if (ia != null) {
                    val seen = HashSet<Int>()
                    for (k in 0 until ia.length()) {
                        val e = ia.getJSONArray(k)
                        val id = e.getInt(0); seen.add(id)
                        if (!items.containsKey(id)) items[id] = Item(id, e.getInt(1), e.getInt(2), e.getDouble(3).toFloat(), e.getDouble(4).toFloat())
                    }
                    items.keys.retainAll(seen)
                }
                val tm = j.optJSONObject("tm")
                if (tm != null) {
                    team = tm.optInt(myId, team)
                    for ((id, p) in players) if (tm.has(id)) p.team = tm.getInt(id)
                }
            }
            sub.startsWith("p/") -> {
                val id = sub.substring(2)
                if (id == myId) return
                val j = JSONObject(text)
                val p = players.getOrPut(id) {
                    RemotePlayer(id).also { np ->
                        np.name = j.optString("n", "?")
                        toasts.add(Toast("دخل ${np.name}", Rules.COLORS[j.optInt("c") % Rules.COLORS.size]))
                    }
                }
                p.name = j.optString("n", "?")
                p.color = j.optInt("c") % Rules.COLORS.size
                p.weapon = j.optInt("w", -1)
                val a = j.getJSONArray("p")
                p.shared = V3(a.getDouble(0).toFloat(), a.getDouble(1).toFloat(), a.getDouble(2).toFloat())
                p.sharedYaw = j.optDouble("y").toFloat()
                val newHp = j.optInt("hp")
                if (newHp < p.hp) p.flash = 1f
                p.hp = newHp
                p.armor = j.optInt("ar")
                p.alive = j.optBoolean("al", true)
                p.protectedNow = j.optBoolean("pr")
                p.anchored = j.optBoolean("an")
                p.elims = j.optInt("k"); p.tags = j.optInt("t"); p.deaths = j.optInt("d")
                p.respawnLeft = j.optInt("rs")
                p.lastSeen = now
            }
            sub == "hit/$myId" -> onHitRequest(JSONObject(text).getString("from"))
            sub == "take" -> if (isHost) { val j = JSONObject(text); hostTake(j.getInt("id"), j.getString("by")) }
            sub == "swap" -> if (isHost && teamsMode && phase == Phase.LOBBY) { val id = text; teams[id] = 1 - (teams[id] ?: 0); sendRoom() }
            sub == "ev" -> {
                val j = JSONObject(text)
                if (j.optString("t") == "got") {
                    if (j.getString("to") == myId) applyPickup(j.getInt("it"), j.optInt("w", -1))
                    return
                }
                val from = j.getString("from"); val to = j.getString("to"); val elim = j.optBoolean("e")
                if (from == myId) {
                    tags++; coins += Rules.TAG_COINS
                    val vn = players[to]?.name ?: "؟"
                    if (elim) { elims++; coins += Rules.ELIM_COINS; hitKill = true; hitSeq++; toasts.add(Toast("أقصيت $vn!", 0xFFFFD233.toInt())); sounds.add(Sfx.Kind.ELIMINATION) }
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
                val wp = Weapons.of(p.weapon)
                shots.add(LaserShot(from, f.fromShared(v(b)), if ((wp?.style ?: 2) == 2) colorOf(p) else (wp?.color ?: colorOf(p)), j.optBoolean("h"), false, wp?.style ?: 2))
                sounds.add(shotSound(p.weapon, true))
            }
            sub == "ctrl" -> {
                val j = JSONObject(text)
                when (j.optString("cmd")) { "reset" -> resetForRound(); "lobby" -> resetLobby() }
            }
            sub == "bye" -> {
                val id = text
                val p = players.remove(id)
                if (p != null) toasts.add(Toast("طلع ${p.name}"))
                if (id == hostId && !isHost) {
                    roomClosed = true
                    mqtt?.publish(base + "room", ByteArray(0), retain = true)
                }
            }
        }
    }

    /** طلب إصابة من لاعب (أو روبوت). صاحب الشخصية يطبق الضرر على نفسه. */
    private fun onHitRequest(from: String) {
        if (phase != Phase.PLAYING || !alive || isProtected || from == myId) return
        val shooterP = players[from]
        if (teamsMode && shooterP != null && !shooterP.isBot && shooterP.team == team) return
        var dmg = Rules.DAMAGE
        if (armor > 0) { val absorb = minOf(armor, dmg); armor -= absorb; dmg -= absorb }
        hp = (hp - dmg).coerceAtLeast(0)
        val shooter = shooterP?.name ?: "؟"
        val elim = hp <= 0
        if (elim) {
            alive = false; deaths++
            respawnAt = now + Rules.RESPAWN_MS
            reloadEnd = 0
            toasts.add(Toast("أقصاك $shooter", 0xFFFF404C.toInt()))
            sounds.add(Sfx.Kind.ELIMINATED)
            if (shooterP?.isBot == true) { shooterP.elims++; shooterP.tags++ }
        } else {
            toasts.add(Toast("أصابك $shooter", 0xFFFF8C8C.toInt()))
            sounds.add(Sfx.Kind.HURT)
            if (shooterP?.isBot == true) shooterP.tags++
        }
        hurtSeq++
        if (!offline) {
            mqtt?.publish(base + "ev", JSONObject().put("from", from).put("to", myId).put("e", elim).toString())
            sendState()
        }
    }

    /** فوهة سلاح لاعب ثاني (للرسم). */
    fun gunPoint(p: RemotePlayer): V3 {
        val m = Weapons.of(p.weapon)?.muzzle ?: V3(0f, 0f, 0.3f)
        return p.world + rotY((if (p.model >= 0) BOT_GUN else GUN_OFFSET) + m * GUN_SCALE, p.worldYaw)
    }

    fun pickColor() {
        val used = players.values.map { it.color }.toSet()
        color = (0 until Rules.COLORS.size).firstOrNull { it !in used } ?: Random.nextInt(Rules.COLORS.size)
    }

    private fun arr(p: V3) = JSONArray().put(r3(p.x)).put(r3(p.y)).put(r3(p.z))
    private fun v(a: JSONArray) = V3(a.getDouble(0).toFloat(), a.getDouble(1).toFloat(), a.getDouble(2).toFloat())
    private fun r3(f: Float) = Math.round(f * 1000.0) / 1000.0
    private fun r1(f: Float) = Math.round(f * 10.0) / 10.0

    companion object {
        val GUN_OFFSET = V3(0.2f, -0.14f, 0.08f)
        val BOT_GUN = V3(0.2f, -0.5f, 0.28f)
        const val GUN_SCALE = 0.85f
    }
}

