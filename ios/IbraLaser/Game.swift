import Foundation
import simd
import UIKit

// ———————————————————————————— رياضيات

struct V3 {
    var x: Float, y: Float, z: Float
    init(_ x: Float = 0, _ y: Float = 0, _ z: Float = 0) { self.x = x; self.y = y; self.z = z }
    static func + (a: V3, b: V3) -> V3 { V3(a.x + b.x, a.y + b.y, a.z + b.z) }
    static func - (a: V3, b: V3) -> V3 { V3(a.x - b.x, a.y - b.y, a.z - b.z) }
    static func * (a: V3, s: Float) -> V3 { V3(a.x * s, a.y * s, a.z * s) }
    func dot(_ o: V3) -> Float { x * o.x + y * o.y + z * o.z }
    var len: Float { sqrtf(dot(self)) }
    var norm: V3 { let l = len; return l > 1e-6 ? self * (1 / l) : V3() }
    static func lerp(_ a: V3, _ b: V3, _ t: Float) -> V3 { a + (b - a) * t }
}

func clamp01(_ v: Float) -> Float { min(max(v, 0), 1) }
/// زاوية الاتجاه (درجات): +Z = 0 و +X = 90 — نفس اصطلاح الأندرويد.
func yawOf(_ d: V3) -> Float { atan2f(d.x, d.z) * 180 / .pi }
func rotY(_ p: V3, _ deg: Float) -> V3 {
    let r = deg * .pi / 180, c = cosf(r), s = sinf(r)
    return V3(p.x * c + p.z * s, p.y, -p.x * s + p.z * c)
}
func lerpAngle(_ a: Float, _ b: Float, _ t: Float) -> Float {
    let d = (fmodf(b - a, 360) + 540).truncatingRemainder(dividingBy: 360) - 180
    return a + d * t
}

/// الفضاء المشترك: نقطة أصل على الأرض + اتجاه.
struct SharedFrame {
    let origin: V3; let yaw: Float
    func toShared(_ w: V3) -> V3 { rotY(w - origin, -yaw) }
    func fromShared(_ s: V3) -> V3 { rotY(s, yaw) + origin }
}

struct Ray {
    let o: V3; let d: V3
    func at(_ t: Float) -> V3 { o + d * t }
    func hitSphere(_ c: V3, _ r: Float) -> Float? {
        let oc = o - c, b = oc.dot(d), cc = oc.dot(oc) - r * r, disc = b * b - cc
        if disc < 0 { return nil }
        let sq = sqrtf(disc), t = -b - sq
        if t > 0 { return t }
        return -b + sq > 0 ? 0 : nil
    }
    func hitCapsule(_ a: V3, _ b: V3, _ r: Float) -> Float? {
        var best: Float?
        for i in 0...6 {
            if let t = hitSphere(V3.lerp(a, b, Float(i) / 6), r), best == nil || t < best! { best = t }
        }
        return best
    }
}

// ———————————————————————————— القواعد

func uiColor(_ h: Int) -> UIColor {
    let r = CGFloat((h >> 16) & 255) / 255.0
    let g = CGFloat((h >> 8) & 255) / 255.0
    let b = CGFloat(h & 255) / 255.0
    return UIColor(red: r, green: g, blue: b, alpha: 1)
}

/// قواعد اللعبة — كل الأسلحة نفس الضرر.
enum Rules {
    static let maxHP = 100, damage = 25, mag = 12, startReserve = 36, maxPlayers = 16
    static let respawn: TimeInterval = 3, protect: TimeInterval = 1.5, round: TimeInterval = 180, countdown: TimeInterval = 3
    static let reload: TimeInterval = 1.5, fireGap: TimeInterval = 0.25, sendGap: TimeInterval = 0.08
    static let range: Float = 10
    static let startCoins = 100, tagCoins = 25, elimCoins = 75
    static let priceAmmo = 100, ammoPack = 60, priceArmor = 150, armorPack = 50, priceHeal = 120
    static let shopRadius: Float = 1.4
    static let itemRespawn: TimeInterval = 12, pickRadius: Float = 0.55, areaR: Float = 2.6, floorAmmo = 24
    static let hexColors: [Int] = [0xFF404C, 0x26D9FF, 0xB4FF3B, 0xFFD233, 0xFF4DBF, 0xFF8C26, 0x9966FF, 0xF2F2F2,
                                   0x00FFB3, 0xFF6E6E, 0x6EA8FF, 0xFFF27A, 0xC77DFF, 0x7CFF7C, 0xFFB86B, 0x9AE6FF]
    static let colors: [UIColor] = hexColors.map { uiColor($0) }
    static let teamColors: [UIColor] = [uiColor(0xFF404C), uiColor(0x2E9BFF)]
    static let teamNames = ["الفريق الأحمر", "الفريق الأزرق"]
    static let botNames = ["صقر", "نمر", "برق", "ذيب", "عاصفة", "نسر", "رعد", "فهد"]
    // شخصيات مكتبة IBRA-3D-LIBRARY (ناس + زومبي)
    static let chars = ["C01", "C02", "C03", "C04", "C05", "C06", "Z01", "Z02", "Z04", "Z05", "Z06", "Z07", "Z08", "Z09", "Z10"]
    static let people = 0...5, zombies = 6...14
    static let personH: Float = 1.75, zombieH: Float = 1.72, personHead: Float = 1.6, zombieHead: Float = 1.55
    static let moveSpeed: Float = 1.6, moveLimit: Float = 6, dash: Float = 1.1
    static let dashCooldown: TimeInterval = 1.8
}

enum Phase: Int { case lobby = 0, countdown = 1, playing = 2, ended = 3 }

/// غرض على الأرض: 0 ذخيرة، 1 صحة، 2 سلاح.
struct Item { let id: Int; let type: Int; let weapon: Int; let x: Float; let z: Float }

final class RemotePlayer {
    let id: String
    var name = "?", color = 0, team = 0, weapon = -1
    var shared = V3(), sharedYaw: Float = 0
    var hp = Rules.maxHP, armor = 0, alive = true, protectedNow = false, anchored = false
    var elims = 0, tags = 0, deaths = 0, respawnLeft = 0
    var lastSeen = Date()
    var isBot = false
    var model = -1, zombie = false
    var prevWorld = V3(), moveAmt: Float = 0, deadSince: TimeInterval = 0
    var world = V3(), worldYaw: Float = 0, hasPose = false, flash: Float = 0
    init(id: String) { self.id = id }
}

final class Bot {
    let p: RemotePlayer
    var target = V3(), nextShot = Date(), respawnAt = Date(), protectUntil = Date()
    init(_ p: RemotePlayer) { self.p = p }
}

/// style: 0 سهم، 1 رصاصة، 2 ليزر.
struct LaserShot { let from: V3; let to: V3; let color: UIColor; let hit: Bool; let style: Int }

enum SfxKind: String, CaseIterable { case laser, laserFar, shotOld, shotOldFar, shotModern, shotModernFar, pickup, buy, zombie, dash, hurt, eliminated, elimination, respawn, reload, reloaded, empty, anchor, start, end, click }

/// حالة اللعبة + الشبكة — كلها على الخيط الرئيسي. اللعب الفردي بنفس المنطق بدون شبكة.
final class Game {
    static let gunOffset = V3(0.2, -0.14, 0.08)
    static let gunScale: Float = 0.85
    static let botGun = V3(0.2, -0.5, 0.28)

    let myId: String
    var myName: String
    var code = ""
    var offline = false
    var isHost = false, hostId = ""
    var phase = Phase.lobby, phaseEndsAt = Date(), round = 0
    var inRoom = false, roomClosed = false
    var teamsMode = false, floorWeapons = false, botCount = 4
    var zombies = true
    var joyX: Float = 0, joyY: Float = 0, moveOffset = V3(), dashRequested = false
    private var dashReadyAt = Date.distantPast
    var shop: V3?, shopYaw: Float = 0
    var items: [Int: Item] = [:]
    private var teams: [String: Int] = [:]
    private var itemSeq = 1
    private var respawnQueue: [(Date, Int)] = []

    var color = 0, team = 0, chosenWeapon = 4, weapon = 4
    var hp = Rules.maxHP, armor = 0, coins = Rules.startCoins, alive = true
    var respawnAt = Date(), protectUntil = Date()
    var elims = 0, tags = 0, deaths = 0
    var ammo = Rules.mag, reserve = 999, reloadEnd: Date?
    var hurtSeq = 0, hitSeq = 0, hitKill = false, shotSeq = 0
    private var nextFire = Date(), lastHint = Date.distantPast
    private var lastTake: [Int: Date] = [:]

    var frame: SharedFrame?
    var myShared = V3(), mySharedYaw: Float = 0, camWorld = V3()

    var players: [String: RemotePlayer] = [:]
    private var bots: [String: Bot] = [:]
    var toasts: [(String, UIColor)] = []
    var shots: [LaserShot] = []
    var sounds: [SfxKind] = []

    var mqtt: Mqtt?
    private var lastSend = Date.distantPast, lastRoomSend = Date.distantPast, lastTick = Date()
    private var lastPhase = Phase.lobby

    init(myId: String, myName: String) { self.myId = myId; self.myName = myName }

    var base: String { "ibraprogram/ibralt/v1/\(code)/" }
    var anchored: Bool { frame != nil }
    var reloading: Bool { reloadEnd.map { $0 > Date() } ?? false }
    var timeLeft: TimeInterval { max(0, phaseEndsAt.timeIntervalSinceNow) }
    var isProtected: Bool { Date() < protectUntil }
    var myColor: UIColor { teamsMode ? Rules.teamColors[team] : Rules.colors[color % Rules.colors.count] }
    func colorOf(_ p: RemotePlayer) -> UIColor { teamsMode ? Rules.teamColors[p.team] : Rules.colors[p.color % Rules.colors.count] }
    var nearShop: Bool {
        guard let s = shop, anchored else { return false }
        return hypotf(myShared.x - s.x, myShared.z - s.z) < Rules.shopRadius
    }
    var canFire: Bool { alive && anchored && weapon >= 0 && (phase == .playing || phase == .lobby) }

    func tick() {
        let now = Date()
        let dt = Float(min(max(now.timeIntervalSince(lastTick), 0.001), 0.1)); lastTick = now
        if !alive && now >= respawnAt {
            alive = true; hp = Rules.maxHP; protectUntil = now + Rules.protect; sounds.append(.respawn)
        }
        if let r = reloadEnd, now >= r {
            reloadEnd = nil
            let take = min(Rules.mag - ammo, reserve)
            ammo += take; reserve -= take
            sounds.append(.reloaded)
        }
        if isHost {
            if phase == .countdown && now >= phaseEndsAt { setPhase(.playing, Rules.round); spawnInitialItems() }
            else if phase == .playing && now >= phaseEndsAt { setPhase(.ended, 0); items.removeAll(); respawnQueue.removeAll() }
            if phase == .playing {
                let due = respawnQueue.filter { $0.0 <= now }
                if !due.isEmpty {
                    respawnQueue.removeAll { $0.0 <= now }
                    for d in due { spawnItem(d.1) }
                    sendRoom()
                }
            }
            if teamsMode { assignTeams() }
            if !offline && now.timeIntervalSince(lastRoomSend) > 1 { sendRoom() }
        }
        if offline { tickBots(dt) }

        if anchored && alive && phase == .playing {
            for it in Array(items.values) {
                if hypotf(myShared.x - it.x, myShared.z - it.z) > Rules.pickRadius { continue }
                if let last = lastTake[it.id], now.timeIntervalSince(last) < 0.9 { continue }
                lastTake[it.id] = now
                if isHost { hostTake(it.id, myId) } else { pub("take", ["id": it.id, "by": myId]) }
            }
        }

        if phase != lastPhase {
            if phase == .playing { sounds.append(.start); toasts.append(("ابدأ! الجولة 3 دقائق", Rules.colors[2])) }
            if phase == .ended { sounds.append(.end) }
            if phase == .lobby { resetLobby() }
            lastPhase = phase
        }
        if !offline {
            for (id, p) in players where now.timeIntervalSince(p.lastSeen) > 6 {
                players.removeValue(forKey: id); toasts.append(("طلع \(p.name)", .white))
            }
            if now.timeIntervalSince(lastSend) >= Rules.sendGap { lastSend = now; sendState() }
        }
    }

    private func setPhase(_ p: Phase, _ dur: TimeInterval) { phase = p; phaseEndsAt = Date() + dur; sendRoom() }

    // ——— أوامر المضيف

    func hostStartRound() {
        guard isHost else { return }
        round += 1
        if shop == nil { shop = V3(0, 1.2, 0) }
        items.removeAll(); respawnQueue.removeAll()
        pub("ctrl", ["cmd": "reset", "r": round])
        resetForRound()
        if offline { spawnBots() }
        setPhase(.countdown, Rules.countdown)
    }

    func hostBackToLobby() {
        guard isHost else { return }
        items.removeAll(); respawnQueue.removeAll()
        pub("ctrl", ["cmd": "lobby"])
        if offline { players.removeAll(); bots.removeAll() }
        setPhase(.lobby, 0)
        resetLobby()
    }

    func hostSetModes(teams t: Bool, floor: Bool) {
        guard isHost, phase == .lobby else { return }
        teamsMode = t; floorWeapons = floor
        if t { assignTeams() }
        sendRoom()
    }

    func placeShop(_ shared: V3, yaw: Float) {
        guard isHost else { return }
        shop = shared; shopYaw = yaw
        sendRoom()
        toasts.append(("انحط متجر الحايط هنا", Rules.colors[3])); sounds.append(.buy)
    }

    private func assignTeams() {
        var ids = [myId]; ids.append(contentsOf: players.keys)
        let set = Set(ids)
        teams = teams.filter { set.contains($0.key) }
        var changed = false
        for id in ids where teams[id] == nil {
            let red = teams.values.filter { $0 == 0 }.count, blue = teams.values.filter { $0 == 1 }.count
            teams[id] = red <= blue ? 0 : 1
            changed = true
        }
        team = teams[myId] ?? 0
        for (id, p) in players { p.team = teams[id] ?? p.team }
        if changed && !offline { sendRoom() }
    }

    func switchTeam() {
        guard teamsMode, phase == .lobby else { return }
        if isHost { team = 1 - team; teams[myId] = team; sendRoom() }
        else { mqtt?.publish(base + "swap", text: myId) }
    }

    // ——— الأغراض على الأرض

    private func spawnInitialItems() {
        items.removeAll()
        let kinds = floorWeapons ? [2, 2, 2, 2, 0, 0, 1] : [0, 0, 0, 1, 1]
        for k in kinds { spawnItem(k) }
        sendRoom()
    }

    private func spawnItem(_ type: Int) {
        var best: (Float, Float)?
        for _ in 0..<20 {
            let a = Float.random(in: 0..<(2 * .pi))
            let r = 0.7 + Float.random(in: 0...1) * (Rules.areaR - 0.7)
            let x = cosf(a) * r, z = sinf(a) * r
            if items.values.allSatisfy({ hypotf($0.x - x, $0.z - z) > 0.7 }) { best = (x, z); break }
            if best == nil { best = (x, z) }
        }
        guard let b = best else { return }
        let id = itemSeq; itemSeq += 1
        items[id] = Item(id: id, type: type, weapon: type == 2 ? Int.random(in: 0..<Weapons.all.count) : -1, x: b.0, z: b.1)
    }

    private func hostTake(_ id: Int, _ by: String) {
        guard let it = items.removeValue(forKey: id) else { return }
        respawnQueue.append((Date() + Rules.itemRespawn, it.type))
        if by == myId { applyPickup(it.type, it.weapon) }
        else if !offline { pub("ev", ["t": "got", "to": by, "it": it.type, "w": it.weapon]) }
        sendRoom()
    }

    private func applyPickup(_ type: Int, _ w: Int) {
        switch type {
        case 0: reserve += Rules.floorAmmo; toasts.append(("+\(Rules.floorAmmo) طلقة", Rules.colors[3]))
        case 1: hp = min(Rules.maxHP, hp + 50); toasts.append(("+50 صحة", Rules.colors[2]))
        default:
            let had = weapon >= 0
            weapon = w
            if !had { ammo = Rules.mag }
            reserve += Rules.mag
            toasts.append(("لكيت: \(Weapons.of(w)?.name ?? "سلاح")", Rules.colors[1]))
        }
        sounds.append(.pickup)
    }

    // ——— المتجر: 0 ذخيرة، 1 درع، 2 صحة

    @discardableResult func buy(_ kind: Int) -> Bool {
        guard nearShop, phase != .ended else { return false }
        let price = kind == 0 ? Rules.priceAmmo : (kind == 1 ? Rules.priceArmor : Rules.priceHeal)
        if coins < price { toasts.append(("رصيدك ما يكفي", Rules.colors[0])); sounds.append(.empty); return false }
        if kind == 2 && hp >= Rules.maxHP { toasts.append(("صحتك كاملة", .white)); return false }
        if kind == 1 && armor >= 100 { toasts.append(("الدرع كامل", .white)); return false }
        coins -= price
        switch kind {
        case 0: reserve += Rules.ammoPack; toasts.append(("اشتريت \(Rules.ammoPack) طلقة", Rules.colors[3]))
        case 1: armor = min(100, armor + Rules.armorPack); toasts.append(("اشتريت درع", Rules.colors[1]))
        default: hp = Rules.maxHP; toasts.append(("رجعت صحتك كاملة", Rules.colors[2]))
        }
        sounds.append(.buy)
        return true
    }

    // ——— التصفير

    func resetLobby() {
        hp = Rules.maxHP; alive = true; armor = 0
        weapon = chosenWeapon; ammo = Rules.mag; reserve = 999; reloadEnd = nil
    }

    private func resetForRound() {
        hp = Rules.maxHP; alive = true; elims = 0; tags = 0; deaths = 0; armor = 0
        moveOffset = V3()
        coins = Rules.startCoins; reloadEnd = nil; protectUntil = Date() + Rules.protect
        if floorWeapons { weapon = -1; ammo = 0; reserve = 0 }
        else { weapon = chosenWeapon; ammo = Rules.mag; reserve = Rules.startReserve }
    }

    func chooseWeapon(_ id: Int) {
        chosenWeapon = id
        if phase == .lobby || (!floorWeapons && weapon >= 0) { weapon = id }
    }

    // ——— الرمي

    func tryFire() -> Bool {
        let now = Date()
        guard alive, anchored, phase == .playing || phase == .lobby else { return false }
        if weapon < 0 { hint("ما عندك سلاح — دوّر عليه بالأرض"); return false }
        guard now >= nextFire, !reloading else { return false }
        if ammo <= 0 {
            if reserve > 0 { startReload() } else { sounds.append(.empty); hint("خلصت الطلقات — لمّ من الأرض أو اشتري من الحايط") }
            return false
        }
        nextFire = now + Rules.fireGap
        ammo -= 1; shotSeq += 1
        if ammo <= 0 && reserve > 0 { startReload() }
        return true
    }

    private func hint(_ s: String) {
        if Date().timeIntervalSince(lastHint) > 1.5 { lastHint = Date(); toasts.append((s, Rules.colors[3])) }
    }

    func startReload() {
        if reloading || ammo == Rules.mag || reserve <= 0 { return }
        reloadEnd = Date() + Rules.reload; sounds.append(.reload)
    }

    func shotSound(_ w: Int, far: Bool) -> SfxKind {
        switch Weapons.of(w)?.era ?? 2 {
        case 0: return far ? .shotOldFar : .shotOld
        case 1: return far ? .shotModernFar : .shotModern
        default: return far ? .laserFar : .laser
        }
    }

    func shotColor(_ w: Int, _ fallback: UIColor) -> UIColor {
        guard let wp = Weapons.of(w), wp.style != 2 else { return fallback }
        return uiColor(wp.color)
    }

    func isEnemy(_ p: RemotePlayer) -> Bool { !teamsMode || p.team != team }

    func afterShot(from: V3, to: V3, target: RemotePlayer?) {
        guard let f = frame else { return }
        let style = Weapons.of(weapon)?.style ?? 2
        shots.append(LaserShot(from: from, to: to, color: shotColor(weapon, myColor), hit: target != nil, style: style))
        sounds.append(shotSound(weapon, far: false))
        if !offline {
            var d: [String: Any] = [:]
            d["id"] = myId; d["a"] = arr(f.toShared(from)); d["b"] = arr(f.toShared(to)); d["h"] = target != nil
            pub("fx", d)
        }
        if let t = target, isEnemy(t) {
            hitSeq += 1; hitKill = false
            if phase == .playing {
                if t.isBot { damageBot(t) } else { pub("hit/" + t.id, ["from": myId]) }
            }
        }
    }

    // ——— الروبوتات

    private func randomSpot(_ y: Float) -> V3 {
        let a = Float.random(in: 0..<(2 * .pi)), r = 0.8 + Float.random(in: 0...1) * (Rules.areaR - 0.8)
        return V3(cosf(a) * r, y, sinf(a) * r)
    }

    private func edgeSpot(_ y: Float) -> V3 {
        let a = Float.random(in: 0..<(2 * .pi)), r = Rules.areaR + 0.5 + Float.random(in: 0...1.2)
        return V3(myShared.x + cosf(a) * r, y, myShared.z + sinf(a) * r)
    }

    private func spawnBots() {
        players.removeAll(); bots.removeAll()
        for i in 0..<botCount {
            let p = RemotePlayer(id: "bot\(i)")
            p.isBot = true; p.anchored = true; p.zombie = zombies; p.color = (i + 1) % Rules.colors.count
            if zombies {
                p.name = "زومبي \(i + 1)"; p.weapon = -1
                p.model = Rules.zombies.lowerBound + i % Rules.zombies.count
                p.shared = edgeSpot(Rules.zombieHead)
            } else {
                p.name = Rules.botNames[i % Rules.botNames.count]; p.weapon = Int.random(in: 0..<Weapons.all.count)
                p.model = Rules.people.lowerBound + i % Rules.people.count
                p.shared = randomSpot(Rules.personHead)
            }
            players[p.id] = p
            let b = Bot(p); b.target = randomSpot(p.shared.y); b.nextShot = Date() + 2.5 + Double.random(in: 0...2)
            bots[p.id] = b
        }
    }

    private func tickBots(_ dt: Float) {
        let now = Date()
        for b in bots.values {
            let p = b.p
            let headY = p.zombie ? Rules.zombieHead : Rules.personHead
            if !p.alive {
                p.respawnLeft = max(0, Int(ceil(b.respawnAt.timeIntervalSinceNow)))
                if now >= b.respawnAt {
                    p.alive = true; p.hp = Rules.maxHP
                    p.shared = p.zombie ? edgeSpot(headY) : randomSpot(headY)
                    b.protectUntil = now + Rules.protect
                }
                continue
            }
            p.protectedNow = now < b.protectUntil
            let toMe = myShared - p.shared
            let meDist = hypotf(toMe.x, toMe.z)

            if p.zombie {
                // الزومبي يمشي عليك ويضربك من قريب
                let speed: Float = 0.42 + Float(p.color % 3) * 0.09
                if anchored && meDist > 0.7 && phase != .ended {
                    let step = min(meDist - 0.6, speed * dt)
                    p.shared = p.shared + V3(toMe.x / meDist * step, 0, toMe.z / meDist * step)
                }
                p.shared = V3(p.shared.x, headY, p.shared.z)
                p.sharedYaw = yawOf(V3(toMe.x, 0, toMe.z))
                if phase == .playing && anchored && alive && meDist < 0.95 && now >= b.nextShot {
                    b.nextShot = now + 1.2 + Double.random(in: 0...0.5)
                    sounds.append(.zombie)
                    if !isProtected { onHitRequest(p.id) }
                }
                continue
            }

            let d = b.target - p.shared
            let dist = hypotf(d.x, d.z)
            if dist < 0.2 { b.target = randomSpot(headY) }
            else {
                let step = min(dist, 0.55 * dt)
                p.shared = p.shared + V3(d.x / dist * step, 0, d.z / dist * step)
            }
            p.shared = V3(p.shared.x, headY, p.shared.z)
            p.sharedYaw = anchored ? yawOf(V3(toMe.x, 0, toMe.z)) : yawOf(V3(d.x, 0, d.z))

            if phase == .playing, anchored, alive, let f = frame, now >= b.nextShot, meDist < 8 {
                b.nextShot = now + 1.1 + Double.random(in: 0...1.3)
                let chance = min(max(0.42 - meDist * 0.03, 0.12), 0.4)
                let hit = Float.random(in: 0...1) < chance && !isProtected
                let muzzle = Weapons.of(p.weapon)?.muzzle ?? V3(0, 0, 0.3)
                let from = f.fromShared(p.shared + rotY(Game.botGun + muzzle * Game.gunScale, p.sharedYaw))
                let target = hit ? camWorld + V3(0, -0.15, 0)
                    : camWorld + V3(Float.random(in: -0.45...0.45), Float.random(in: -0.2...0.4), Float.random(in: -0.45...0.45))
                shots.append(LaserShot(from: from, to: target, color: shotColor(p.weapon, colorOf(p)), hit: hit, style: Weapons.of(p.weapon)?.style ?? 2))
                sounds.append(shotSound(p.weapon, far: true))
                if hit { onHitRequest(p.id) }
            }
        }
    }

    /// الحركة بالجويستك + التفادي. camYawShared = اتجاه نظري بالفضاء المشترك.
    func applyMovement(_ dt: Float, camYawShared: Float) {
        guard anchored, alive, phase != .ended else { dashRequested = false; return }
        let fwd = rotY(V3(0, 0, 1), camYawShared)
        let right = rotY(fwd, -90)
        var mv = fwd * joyY + right * joyX
        if mv.len > 1 { mv = mv.norm }
        var o = moveOffset + mv * (Rules.moveSpeed * dt)
        if dashRequested {
            dashRequested = false
            if Date() >= dashReadyAt {
                dashReadyAt = Date() + Rules.dashCooldown
                let dir = mv.len > 0.1 ? mv.norm : fwd * -1
                o = o + dir * Rules.dash
                protectUntil = max(protectUntil, Date() + 0.35)
                sounds.append(.dash)
            }
        }
        let l = hypotf(o.x, o.z)
        if l > Rules.moveLimit { o = V3(o.x / l * Rules.moveLimit, 0, o.z / l * Rules.moveLimit) }
        moveOffset = V3(o.x, 0, o.z)
    }

    private func damageBot(_ p: RemotePlayer) {
        guard let b = bots[p.id], p.alive, Date() >= b.protectUntil else { return }
        p.hp = max(0, p.hp - Rules.damage); p.flash = 1
        tags += 1; coins += Rules.tagCoins
        if p.hp <= 0 {
            p.alive = false; p.deaths += 1; b.respawnAt = Date() + Rules.respawn
            elims += 1; coins += Rules.elimCoins; hitKill = true; hitSeq += 1
            toasts.append(("أقصيت \(p.name)!", Rules.colors[3])); sounds.append(.elimination)
        } else { toasts.append(("أصبت \(p.name)", .white)) }
    }

    // ——— إرسال

    private func pub(_ sub: String, _ obj: [String: Any], retain: Bool = false) {
        guard !offline, let d = try? JSONSerialization.data(withJSONObject: obj) else { return }
        mqtt?.publish(base + sub, d, retain: retain)
    }

    private func sendState() {
        guard let m = mqtt, m.connected, inRoom else { return }
        let rs = alive ? 0 : Int(ceil(max(0, respawnAt.timeIntervalSinceNow)))
        var d: [String: Any] = [:]
        d["n"] = myName; d["c"] = color; d["w"] = weapon; d["p"] = arr(myShared)
        d["y"] = Double((mySharedYaw * 10).rounded() / 10)
        d["hp"] = hp; d["ar"] = armor; d["al"] = alive; d["pr"] = isProtected; d["an"] = anchored
        d["k"] = elims; d["t"] = tags; d["d"] = deaths; d["rs"] = rs
        pub("p/" + myId, d)
    }

    func sendRoom() {
        lastRoomSend = Date()
        if offline { return }
        var d: [String: Any] = [:]
        d["host"] = myId; d["hn"] = myName; d["ph"] = phase.rawValue; d["left"] = Int(timeLeft * 1000); d["r"] = round
        d["mm"] = teamsMode ? 1 : 0; d["wm"] = floorWeapons ? 1 : 0
        var its: [[Any]] = []
        for i in items.values {
            let row: [Any] = [i.id, i.type, i.weapon, r3(i.x), r3(i.z)]
            its.append(row)
        }
        d["it"] = its
        d["tm"] = teams
        if let s = shop { var a = arr(s); a.append(Double((shopYaw * 10).rounded() / 10)); d["shop"] = a }
        pub("room", d, retain: true)
    }

    // ——— استقبال

    func handle(_ topic: String, _ payload: Data) {
        guard topic.hasPrefix(base) else { return }
        let sub = String(topic.dropFirst(base.count))
        if sub == "room" && payload.isEmpty { if !isHost { roomClosed = true }; return }
        if sub == "bye" {
            let id = String(decoding: payload, as: UTF8.self)
            if let p = players.removeValue(forKey: id) { toasts.append(("طلع \(p.name)", .white)) }
            if id == hostId && !isHost { roomClosed = true; mqtt?.publish(base + "room", Data(), retain: true) }
            return
        }
        if sub == "swap" {
            if isHost && teamsMode && phase == .lobby {
                let id = String(decoding: payload, as: UTF8.self)
                teams[id] = 1 - (teams[id] ?? 0); sendRoom()
            }
            return
        }
        guard let j = (try? JSONSerialization.jsonObject(with: payload)) as? [String: Any] else { return }

        if sub == "room" {
            guard let h = j["host"] as? String, h != myId, !isHost else { return }
            hostId = h
            phase = Phase(rawValue: int(j["ph"])) ?? .lobby
            phaseEndsAt = Date() + Double(int(j["left"])) / 1000
            round = int(j["r"])
            teamsMode = int(j["mm"]) == 1
            floorWeapons = int(j["wm"]) == 1
            if let sa = j["shop"] as? [Any], sa.count >= 3 {
                shop = V3(flt(sa[0]), flt(sa[1]), flt(sa[2]))
                if sa.count > 3 { shopYaw = flt(sa[3]) }
            } else { shop = nil }
            if let ia = j["it"] as? [[Any]] {
                var seen = Set<Int>()
                for e in ia where e.count >= 5 {
                    let id = int(e[0]); seen.insert(id)
                    if items[id] == nil { items[id] = Item(id: id, type: int(e[1]), weapon: int(e[2]), x: flt(e[3]), z: flt(e[4])) }
                }
                items = items.filter { seen.contains($0.key) }
            }
            if let tm = j["tm"] as? [String: Any] {
                if let mine = tm[myId] { team = int(mine) }
                for (id, p) in players { if let v = tm[id] { p.team = int(v) } }
            }
        } else if sub.hasPrefix("p/") {
            let id = String(sub.dropFirst(2))
            if id == myId { return }
            let p: RemotePlayer
            if let e = players[id] { p = e } else {
                p = RemotePlayer(id: id); players[id] = p
                toasts.append(("دخل \(j["n"] as? String ?? "?")", Rules.colors[int(j["c"]) % Rules.colors.count]))
            }
            p.name = j["n"] as? String ?? "?"
            p.color = int(j["c"]) % Rules.colors.count
            p.weapon = j["w"] == nil ? -1 : int(j["w"])
            if let a = j["p"] as? [Any], a.count == 3 { p.shared = V3(flt(a[0]), flt(a[1]), flt(a[2])) }
            p.sharedYaw = flt(j["y"])
            let hp = int(j["hp"]); if hp < p.hp { p.flash = 1 }; p.hp = hp
            p.armor = int(j["ar"])
            p.alive = j["al"] as? Bool ?? true
            p.protectedNow = j["pr"] as? Bool ?? false
            p.anchored = j["an"] as? Bool ?? false
            p.elims = int(j["k"]); p.tags = int(j["t"]); p.deaths = int(j["d"]); p.respawnLeft = int(j["rs"])
            p.lastSeen = Date()
        } else if sub == "hit/" + myId {
            if let from = j["from"] as? String { onHitRequest(from) }
        } else if sub == "take" {
            if isHost, let by = j["by"] as? String { hostTake(int(j["id"]), by) }
        } else if sub == "ev" {
            if j["t"] as? String == "got" {
                if j["to"] as? String == myId { applyPickup(int(j["it"]), j["w"] == nil ? -1 : int(j["w"])) }
                return
            }
            guard let from = j["from"] as? String, let to = j["to"] as? String else { return }
            let elim = j["e"] as? Bool ?? false
            if from == myId {
                tags += 1; coins += Rules.tagCoins
                let vn = players[to]?.name ?? "؟"
                if elim { elims += 1; coins += Rules.elimCoins; hitKill = true; hitSeq += 1; toasts.append(("أقصيت \(vn)!", Rules.colors[3])); sounds.append(.elimination) }
                else { toasts.append(("أصبت \(vn)", .white)) }
            } else if elim && to != myId {
                toasts.append(("\(players[from]?.name ?? "؟") أقصى \(players[to]?.name ?? "؟")", UIColor(white: 1, alpha: 0.6)))
            }
        } else if sub == "fx" {
            guard let id = j["id"] as? String, id != myId, let f = frame, let p = players[id],
                  let a = j["a"] as? [Any], let b = j["b"] as? [Any], a.count == 3, b.count == 3 else { return }
            let from = p.hasPose ? gunPoint(p) : f.fromShared(V3(flt(a[0]), flt(a[1]), flt(a[2])))
            let to = f.fromShared(V3(flt(b[0]), flt(b[1]), flt(b[2])))
            shots.append(LaserShot(from: from, to: to, color: shotColor(p.weapon, colorOf(p)), hit: j["h"] as? Bool ?? false, style: Weapons.of(p.weapon)?.style ?? 2))
            sounds.append(shotSound(p.weapon, far: true))
        } else if sub == "ctrl" {
            let cmd = j["cmd"] as? String
            if cmd == "reset" { resetForRound() } else if cmd == "lobby" { resetLobby() }
        }
    }

    private func onHitRequest(_ from: String) {
        guard phase == .playing, alive, !isProtected, from != myId else { return }
        let sp = players[from]
        if teamsMode, let s = sp, !s.isBot, s.team == team { return }
        var dmg = Rules.damage
        if armor > 0 { let absorb = min(armor, dmg); armor -= absorb; dmg -= absorb }
        hp = max(0, hp - dmg)
        let shooter = sp?.name ?? "؟"
        let elim = hp <= 0
        if elim {
            alive = false; deaths += 1; respawnAt = Date() + Rules.respawn; reloadEnd = nil
            toasts.append(("أقصاك \(shooter)", Rules.colors[0])); sounds.append(.eliminated)
            if let s = sp, s.isBot { s.elims += 1; s.tags += 1 }
        } else {
            toasts.append(("أصابك \(shooter)", UIColor(red: 1, green: 0.55, blue: 0.55, alpha: 1))); sounds.append(.hurt)
            if let s = sp, s.isBot { s.tags += 1 }
        }
        hurtSeq += 1
        if !offline { pub("ev", ["from": from, "to": myId, "e": elim]); sendState() }
    }

    func gunPoint(_ p: RemotePlayer) -> V3 {
        let m = Weapons.of(p.weapon)?.muzzle ?? V3(0, 0, 0.3)
        return p.world + rotY((p.model >= 0 ? Game.botGun : Game.gunOffset) + m * Game.gunScale, p.worldYaw)
    }

    func pickColor() {
        let used = Set(players.values.map { $0.color })
        color = (0..<Rules.colors.count).first { !used.contains($0) } ?? Int.random(in: 0..<Rules.colors.count)
    }

    private func arr(_ p: V3) -> [Double] { [r3(p.x), r3(p.y), r3(p.z)] }
    private func r3(_ f: Float) -> Double { (Double(f) * 1000).rounded() / 1000 }
    private func int(_ a: Any?) -> Int { (a as? NSNumber)?.intValue ?? 0 }
    private func flt(_ a: Any?) -> Float { (a as? NSNumber)?.floatValue ?? 0 }
}
