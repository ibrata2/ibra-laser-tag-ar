import AVFoundation

/// أصوات مولّدة بالكود (نفس أصوات الأندرويد).
final class Sfx {
    private var players: [SfxKind: [AVAudioPlayer]] = [:]
    private var next: [SfxKind: Int] = [:]
    private let rate = 22050

    init() {
        try? AVAudioSession.sharedInstance().setCategory(.ambient, options: [.mixWithOthers])
        try? AVAudioSession.sharedInstance().setActive(true)
        func lerp(_ a: Float, _ b: Float, _ t: Float) -> Float { a + (b - a) * t }
        func sq(_ f: Float, _ t: Float) -> Float { sinf(2 * Float.pi * f * t) >= 0 ? Float(1) : Float(-1) }
        func noise() -> Float { Float.random(in: -1...1) }
        func env(_ t: Float, _ d: Float, _ a: Float) -> Float { clamp01(t / a) * clamp01(1 - t / d) }
        func step3(_ t: Float, _ t1: Float, _ t2: Float, _ a: Float, _ b: Float, _ c: Float) -> Float { t < t1 ? a : (t < t2 ? b : c) }
        mk(.laser, 0.18) { t, d in sq(lerp(1900, 320, t / d), t) * env(t, d, 0.003) * 0.35 }
        mk(.laserFar, 0.18) { t, d in sq(lerp(1500, 280, t / d), t) * env(t, d, 0.003) * 0.18 }
        mk(.shotOld, 0.22) { t, d in (noise() * clamp01(1 - t / 0.05) * 0.6 + sinf(2 * Float.pi * lerp(260, 120, t / d) * t) * 0.5) * env(t, d, 0.002) * 0.6 }
        mk(.shotOldFar, 0.22) { t, d in (noise() * clamp01(1 - t / 0.05) * 0.6 + sinf(2 * Float.pi * lerp(260, 120, t / d) * t) * 0.5) * env(t, d, 0.002) * 0.3 }
        mk(.shotModern, 0.25) { t, _ in (noise() * expf(-t * 28) + sinf(2 * Float.pi * 90 * t) * expf(-t * 18) * 0.6) * 0.7 }
        mk(.shotModernFar, 0.25) { t, _ in (noise() * expf(-t * 28) + sinf(2 * Float.pi * 90 * t) * expf(-t * 18) * 0.6) * 0.32 }
        mk(.pickup, 0.3) { t, d in sinf(2 * Float.pi * step3(t, 0.1, 0.2, 660, 990, 1320) * t) * env(t, d, 0.005) * 0.4 }
        mk(.buy, 0.35) { t, d in sq(step3(t, 0.12, 9, 1046, 1568, 1568), t) * env(t, d, 0.005) * 0.25 }
        mk(.zombie, 0.5) { t, d in (noise() * 0.35 + sinf(2 * Float.pi * (85 + sinf(2 * Float.pi * 7 * t) * 25) * t) * 0.8) * env(t, d, 0.03) * 0.55 }
        mk(.dash, 0.22) { t, d in noise() * env(t, d, 0.02) * clamp01(1 - t / d) * 0.45 }
        mk(.hurt, 0.25) { t, d in (noise() * 0.5 + sinf(2 * Float.pi * lerp(180, 60, t / d) * t)) * env(t, d, 0.002) * 0.6 }
        mk(.eliminated, 0.7) { t, d in sq(lerp(400, 70, t / d), t) * env(t, d, 0.01) * 0.35 }
        mk(.elimination, 0.45) { t, d in sq(step3(t, 0.15, 0.3, 660, 880, 1320), t) * env(t, d, 0.005) * 0.3 }
        mk(.respawn, 0.5) { t, d in sinf(2 * Float.pi * lerp(300, 1200, t / d) * t) * env(t, d, 0.02) * 0.4 }
        mk(.reload, 0.2) { t, _ in (t < 0.05 || (t > 0.12 && t < 0.16) ? noise() : Float(0)) * 0.5 }
        mk(.reloaded, 0.12) { t, d in sq(1500, t) * env(t, d, 0.002) * 0.25 }
        mk(.empty, 0.06) { t, d in noise() * env(t, d, 0.001) * 0.4 }
        mk(.anchor, 0.35) { t, d in sinf(2 * Float.pi * step3(t, 0.12, 9, 880, 1320, 1320) * t) * env(t, d, 0.005) * 0.45 }
        mk(.start, 0.6) { t, d in sq(step3(t, 0.2, 0.4, 523, 659, 784), t) * env(t, d, 0.01) * 0.3 }
        mk(.end, 0.8) { t, d in sq(step3(t, 0.27, 0.54, 784, 659, 523), t) * env(t, d, 0.01) * 0.3 }
        mk(.click, 0.04) { t, d in sq(2200, t) * env(t, d, 0.001) * 0.2 }
    }

    private func mk(_ k: SfxKind, _ dur: Float, _ g: (Float, Float) -> Float) {
        let n = Int(dur * Float(rate))
        var d = Data()
        func u32(_ v: UInt32) { var x = v.littleEndian; d.append(Data(bytes: &x, count: 4)) }
        func u16(_ v: UInt16) { var x = v.littleEndian; d.append(Data(bytes: &x, count: 2)) }
        d.append(Data("RIFF".utf8)); u32(UInt32(36 + n * 2)); d.append(Data("WAVE".utf8))
        d.append(Data("fmt ".utf8)); u32(16); u16(1); u16(1); u32(UInt32(rate)); u32(UInt32(rate * 2)); u16(2); u16(16)
        d.append(Data("data".utf8)); u32(UInt32(n * 2))
        for i in 0..<n {
            let v = max(-1, min(1, g(Float(i) / Float(rate), dur)))
            u16(UInt16(bitPattern: Int16(v * 32000)))
        }
        players[k] = (0..<3).compactMap { _ in
            let p = try? AVAudioPlayer(data: d); p?.prepareToPlay(); return p
        }
    }

    func play(_ k: SfxKind) {
        guard let list = players[k], !list.isEmpty else { return }
        let i = next[k, default: 0]
        next[k] = (i + 1) % list.count
        let p = list[i]; p.currentTime = 0; p.play()
    }
}
