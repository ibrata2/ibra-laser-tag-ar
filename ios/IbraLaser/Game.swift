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

enum Rules {
    static let maxHP = 100, damage = 25, mag = 12, maxPlayers = 8
    static let respawn: TimeInterval = 3, protect: TimeInterval = 1.5, round: TimeInterval = 180, countdown: TimeInterval = 3
    static let reload: TimeInterval = 1.5, fireGap: TimeInterval = 0.25, sendGap: TimeInterval = 0.08
    static let range: Float = 10
    static let hexColors: [Int] = [0xFF404C, 0x26D9FF, 0xB4FF3B, 0xFFD233, 0xFF4DBF, 0xFF8C26, 0x9966FF, 0xF2F2F2]
    static let colors: [UIColor] = hexColors.map { (h: Int) -> UIColor in
        let r = CGFloat((h >> 16) & 255) / 255.0
        let g = CGFloat((h >> 8) & 255) / 255.0
        let b = CGFloat(h & 255) / 255.0
        return UIColor(red: r, green: g, blue: b, alpha: 1)
    }
}

enum Phase: Int { case lobby = 0, countdown = 1, playing = 2, ended = 3 }

final class RemotePlayer {
    let id: String
    var name = "?", color = 0
    var shared = V3(), sharedYaw: Float = 0
    var hp = Rules.maxHP, alive = true, protectedNow = false, anchored = false
    var elims = 0, tags = 0, deaths = 0, respawnLeft = 0
    var lastSeen = Date()
    var world = V3(), worldYaw: Float = 0, hasPose = false, flash: Float = 0
    init(id: String) { self.id = id }
}

struct LaserShot { let from: V3; let to: V3; let color: UIColor; let hit: Bool }

enum SfxKind: String, CaseIterable { case laser, laserFar, hurt, eliminated, elimination, respawn, reload, reloaded, empty, anchor, start, end, click }

/// حالة اللعبة + الشبكة — كلها على الخيط الرئيسي.
final class Game {
    let myId: String
    var myName: String
    var code = ""
    var isHost = false, hostId = ""
    var phase = Phase.lobby, phaseEndsAt = Date(), round = 0
    var inRoom = false, roomClosed = false

    var color = 0, hp = Rules.maxHP, alive = true
    var respawnAt = Date(), protectUntil = Date()
    var elims = 0, tags = 0, deaths = 0
    var ammo = Rules.mag, reloadEnd: Date?
    var hurtSeq = 0, hitSeq = 0, hitKill = false
    private var nextFire = Date()

    var frame: SharedFrame?
    var myShared = V3(), mySharedYaw: Float = 0

    var players: [String: RemotePlayer] = [:]
    var toasts: [(String, UIColor)] = []
    var shots: [LaserShot] = []
    var sounds: [SfxKind] = []

    var mqtt: Mqtt?
    private var lastSend = Date.distantPast, lastRoomSend = Date.distantPast
    private var lastPhase = Phase.lobby

    init(myId: String, myName: String) { self.myId = myId; self.myName = myName }

    var base: String { "ibraprogram/ibralt/v1/\(code)/" }
    var anchored: Bool { frame != nil }
    var reloading: Bool { reloadEnd.map { $0 > Date() } ?? false }
    var timeLeft: TimeInterval { max(0, phaseEndsAt.timeIntervalSinceNow) }
    var isProtected: Bool { Date() < protectUntil }
    var canFire: Bool { alive && anchored && (phase == .playing || phase == .lobby) }

    func tick() {
        let now = Date()
        if !alive && now >= respawnAt {
            alive = true; hp = Rules.maxHP; protectUntil = now + Rules.protect; sounds.append(.respawn)
        }
        if let r = reloadEnd, now >= r { reloadEnd = nil; ammo = Rules.mag; sounds.append(.reloaded) }

        if isHost {
            if phase == .countdown && now >= phaseEndsAt { setPhase(.playing, Rules.round) }
            else if phase == .playing && now >= phaseEndsAt { setPhase(.ended, 0) }
            if now.timeIntervalSince(lastRoomSend) > 1 { sendRoom() }
        }
        if phase != lastPhase {
            if phase == .playing { sounds.append(.start); toasts.append(("ابدأ! الجولة 3 دقائق", Rules.colors[2])) }
            if phase == .ended { sounds.append(.end) }
            lastPhase = phase
        }
        for (id, p) in players where now.timeIntervalSince(p.lastSeen) > 6 {
            players.removeValue(forKey: id); toasts.append(("طلع \(p.name)", .white))
        }
        if now.timeIntervalSince(lastSend) >= Rules.sendGap { lastSend = now; sendState() }
    }

    private func setPhase(_ p: Phase, _ dur: TimeInterval) { phase = p; phaseEndsAt = Date() + dur; sendRoom() }

    func hostStartRound() {
        guard isHost else { return }
        round += 1
        pub("ctrl", ["cmd": "reset", "r": round])
        resetForRound(); setPhase(.countdown, Rules.countdown)
    }

    func hostBackToLobby() {
        guard isHost else { return }
        pub("ctrl", ["cmd": "reset", "r": round])
        resetForRound(); setPhase(.lobby, 0)
    }

    private func resetForRound() {
        hp = Rules.maxHP; alive = true; elims = 0; tags = 0; deaths = 0
        ammo = Rules.mag; reloadEnd = nil; protectUntil = Date() + Rules.protect
    }

    func tryFire() -> Bool {
        let now = Date()
        guard canFire, now >= nextFire, !reloading else { return false }
        if ammo <= 0 { sounds.append(.empty); startReload(); return false }
        nextFire = now + Rules.fireGap
        ammo -= 1
        if ammo <= 0 { startReload() }
        return true
    }

    func startReload() {
        if reloading || ammo == Rules.mag { return }
        reloadEnd = Date() + Rules.reload; sounds.append(.reload)
    }

    func afterShot(from: V3, to: V3, target: RemotePlayer?) {
        guard let f = frame else { return }
        shots.append(LaserShot(from: from, to: to, color: Rules.colors[color], hit: target != nil))
        sounds.append(.laser)
        var d: [String: Any] = [:]
        d["id"] = myId; d["a"] = arr(f.toShared(from)); d["b"] = arr(f.toShared(to)); d["h"] = target != nil
        pub("fx", d)
        if let t = target {
            hitSeq += 1; hitKill = false
            if phase == .playing { pub("hit/" + t.id, ["from": myId]) }
        }
    }

    // ——— إرسال

    private func pub(_ sub: String, _ obj: [String: Any], retain: Bool = false) {
        guard let d = try? JSONSerialization.data(withJSONObject: obj) else { return }
        mqtt?.publish(base + sub, d, retain: retain)
    }

    private func sendState() {
        guard let m = mqtt, m.connected, inRoom else { return }
        let rs = alive ? 0 : Int(ceil(max(0, respawnAt.timeIntervalSinceNow)))
        var d: [String: Any] = [:]
        d["n"] = myName; d["c"] = color; d["p"] = arr(myShared)
        d["y"] = Double((mySharedYaw * 10).rounded() / 10)
        d["hp"] = hp; d["al"] = alive; d["pr"] = isProtected; d["an"] = anchored
        d["k"] = elims; d["t"] = tags; d["d"] = deaths; d["rs"] = rs
        pub("p/" + myId, d)
    }

    func sendRoom() {
        lastRoomSend = Date()
        var d: [String: Any] = [:]
        d["host"] = myId; d["hn"] = myName; d["ph"] = phase.rawValue; d["left"] = Int(timeLeft * 1000); d["r"] = round
        pub("room", d, retain: true)
    }

    // ——— استقبال

    func handle(_ topic: String, _ payload: Data) {
        guard topic.hasPrefix(base) else { return }
        let sub = String(topic.dropFirst(base.count))
        if sub == "room" {
            if payload.isEmpty { if !isHost { roomClosed = true }; return }
        }
        if sub == "bye" {
            let id = String(decoding: payload, as: UTF8.self)
            if let p = players.removeValue(forKey: id) { toasts.append(("طلع \(p.name)", .white)) }
            if id == hostId && !isHost { roomClosed = true; mqtt?.publish(base + "room", Data(), retain: true) }
            return
        }
        guard let j = (try? JSONSerialization.jsonObject(with: payload)) as? [String: Any] else { return }

        if sub == "room" {
            guard let h = j["host"] as? String, h != myId, !isHost else { return }
            hostId = h
            phase = Phase(rawValue: int(j["ph"])) ?? .lobby
            phaseEndsAt = Date() + Double(int(j["left"])) / 1000
            round = int(j["r"])
        } else if sub.hasPrefix("p/") {
            let id = String(sub.dropFirst(2))
            if id == myId { return }
            let p: RemotePlayer
            if let e = players[id] { p = e } else {
                p = RemotePlayer(id: id); players[id] = p
                toasts.append(("دخل \(j["n"] as? String ?? "?")", Rules.colors[int(j["c"]) % 8]))
            }
            p.name = j["n"] as? String ?? "?"
            p.color = int(j["c"]) % Rules.colors.count
            if let a = j["p"] as? [Any], a.count == 3 { p.shared = V3(flt(a[0]), flt(a[1]), flt(a[2])) }
            p.sharedYaw = flt(j["y"])
            let hp = int(j["hp"]); if hp < p.hp { p.flash = 1 }; p.hp = hp
            p.alive = j["al"] as? Bool ?? true
            p.protectedNow = j["pr"] as? Bool ?? false
            p.anchored = j["an"] as? Bool ?? false
            p.elims = int(j["k"]); p.tags = int(j["t"]); p.deaths = int(j["d"]); p.respawnLeft = int(j["rs"])
            p.lastSeen = Date()
        } else if sub == "hit/" + myId {
            if let from = j["from"] as? String { onHitRequest(from) }
        } else if sub == "ev" {
            guard let from = j["from"] as? String, let to = j["to"] as? String else { return }
            let elim = j["e"] as? Bool ?? false
            if from == myId {
                tags += 1
                let vn = players[to]?.name ?? "؟"
                if elim { elims += 1; hitKill = true; hitSeq += 1; toasts.append(("أقصيت \(vn)!", Rules.colors[3])); sounds.append(.elimination) }
                else { toasts.append(("أصبت \(vn)", .white)) }
            } else if elim && to != myId {
                toasts.append(("\(players[from]?.name ?? "؟") أقصى \(players[to]?.name ?? "؟")", UIColor(white: 1, alpha: 0.6)))
            }
        } else if sub == "fx" {
            guard let id = j["id"] as? String, id != myId, let f = frame, let p = players[id],
                  let a = j["a"] as? [Any], let b = j["b"] as? [Any], a.count == 3, b.count == 3 else { return }
            let from = p.hasPose ? gunPoint(p) : f.fromShared(V3(flt(a[0]), flt(a[1]), flt(a[2])))
            shots.append(LaserShot(from: from, to: f.fromShared(V3(flt(b[0]), flt(b[1]), flt(b[2]))), color: Rules.colors[p.color], hit: j["h"] as? Bool ?? false))
            sounds.append(.laserFar)
        } else if sub == "ctrl" {
            if j["cmd"] as? String == "reset" { resetForRound() }
        }
    }

    private func onHitRequest(_ from: String) {
        guard phase == .playing, alive, !isProtected, from != myId else { return }
        hp = max(0, hp - Rules.damage)
        let shooter = players[from]?.name ?? "؟"
        let elim = hp <= 0
        if elim {
            alive = false; deaths += 1; respawnAt = Date() + Rules.respawn
            toasts.append(("أقصاك \(shooter)", Rules.colors[0])); sounds.append(.eliminated)
        } else {
            toasts.append(("أصابك \(shooter)", UIColor(red: 1, green: 0.55, blue: 0.55, alpha: 1))); sounds.append(.hurt)
        }
        hurtSeq += 1
        pub("ev", ["from": from, "to": myId, "e": elim])
        sendState()
    }

    func gunPoint(_ p: RemotePlayer) -> V3 { p.world + rotY(V3(0.18, -0.12, 0.36), p.worldYaw) }

    func pickColor() {
        let used = Set(players.values.map { $0.color })
        color = (0..<Rules.colors.count).first { !used.contains($0) } ?? Int.random(in: 0..<Rules.colors.count)
    }

    private func arr(_ p: V3) -> [Double] { [p.x, p.y, p.z].map { (Double($0) * 1000).rounded() / 1000 } }
    private func int(_ a: Any?) -> Int { (a as? NSNumber)?.intValue ?? 0 }
    private func flt(_ a: Any?) -> Float { (a as? NSNumber)?.floatValue ?? 0 }
}
