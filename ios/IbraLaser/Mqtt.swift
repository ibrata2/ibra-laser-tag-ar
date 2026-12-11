import Foundation
import Network

/// عميل MQTT 3.1.1 صغير (QoS 0) — يتصل بسيرفر عام ومجاني بدون حساب. نفس بروتوكول نسخة الأندرويد.
final class Mqtt {
    static let brokers: [(String, UInt16)] = [("broker.emqx.io", 1883), ("broker.hivemq.com", 1883), ("test.mosquitto.org", 1883)]

    private let clientId: String
    private let willTopic: String?
    private let willPayload: Data
    private let onMessage: (String, Data) -> Void
    private let onLost: () -> Void
    private let queue = DispatchQueue(label: "ibra.mqtt")
    private var conn: NWConnection?
    private var buffer = Data()
    private var pingTimer: DispatchSourceTimer?
    private var packetId: UInt16 = 1
    private(set) var connected = false
    private var closing = false

    init(clientId: String, willTopic: String?, willPayload: Data, onMessage: @escaping (String, Data) -> Void, onLost: @escaping () -> Void) {
        self.clientId = clientId; self.willTopic = willTopic; self.willPayload = willPayload
        self.onMessage = onMessage; self.onLost = onLost
    }

    /// يجرب السيرفرات بالترتيب (نفس الترتيب على كل الأجهزة). ينادى من خيط خلفي.
    func connectBlocking() -> Bool {
        for (host, port) in Mqtt.brokers {
            if tryConnect(host: host, port: port) { return true }
        }
        return false
    }

    private func tryConnect(host: String, port: UInt16) -> Bool {
        let sem = DispatchSemaphore(value: 0)
        var ok = false
        let c = NWConnection(host: NWEndpoint.Host(host), port: NWEndpoint.Port(rawValue: port)!, using: .tcp)
        var done = false
        c.stateUpdateHandler = { [weak self] st in
            guard let self = self else { return }
            switch st {
            case .ready:
                c.send(content: self.connectPacket(), completion: .contentProcessed { _ in })
                c.receive(minimumIncompleteLength: 4, maximumLength: 4) { data, _, _, _ in
                    if let d = data, d.count == 4, d[0] == 0x20, d[3] == 0 { ok = true }
                    if !done { done = true; sem.signal() }
                }
            case .failed, .cancelled:
                if !done { done = true; sem.signal() }
                if self.conn === c { self.lost() }
            default: break
            }
        }
        c.start(queue: queue)
        _ = sem.wait(timeout: .now() + 6)
        if !ok { c.stateUpdateHandler = nil; c.cancel(); return false }
        conn = c
        connected = true
        receiveLoop()
        startPing()
        return true
    }

    func subscribe(_ topic: String) {
        var v = Data()
        let id = packetId; packetId &+= 1
        v.append(UInt8(id >> 8)); v.append(UInt8(id & 255))
        Mqtt.str(&v, topic); v.append(0)
        send(Mqtt.packet(0x82, v))
    }

    func publish(_ topic: String, _ payload: Data, retain: Bool = false) {
        var v = Data()
        Mqtt.str(&v, topic); v.append(payload)
        send(Mqtt.packet(retain ? 0x31 : 0x30, v))
    }

    func publish(_ topic: String, text: String, retain: Bool = false) { publish(topic, Data(text.utf8), retain: retain) }

    func close() {
        closing = true
        pingTimer?.cancel()
        send(Data([0xE0, 0]))
        queue.asyncAfter(deadline: .now() + 0.2) { [conn] in conn?.cancel() }
        connected = false
    }

    private func send(_ d: Data) {
        conn?.send(content: d, completion: .contentProcessed { [weak self] err in
            if err != nil { self?.lost() }
        })
    }

    private func startPing() {
        let t = DispatchSource.makeTimerSource(queue: queue)
        t.schedule(deadline: .now() + 15, repeating: 15)
        t.setEventHandler { [weak self] in self?.send(Data([0xC0, 0])) }
        t.resume()
        pingTimer = t
    }

    private func receiveLoop() {
        conn?.receive(minimumIncompleteLength: 1, maximumLength: 65536) { [weak self] data, _, isComplete, err in
            guard let self = self else { return }
            if let d = data { self.buffer.append(d); self.parse() }
            if err != nil || isComplete { self.lost(); return }
            self.receiveLoop()
        }
    }

    private func parse() {
        while buffer.count >= 2 {
            let bytes = [UInt8](buffer)
            var mul = 1, len = 0, i = 1
            var complete = false
            while i < bytes.count {
                let b = Int(bytes[i]); len += (b & 127) * mul; mul *= 128; i += 1
                if b & 128 == 0 { complete = true; break }
                if i > 4 { buffer.removeAll(); return }
            }
            if !complete || bytes.count < i + len { return }
            let h = bytes[0]
            let body = Array(bytes[i..<(i + len)])
            buffer = Data(bytes[(i + len)...])
            if h & 0xF0 == 0x30, body.count >= 2 {
                let tl = Int(body[0]) << 8 | Int(body[1])
                guard body.count >= 2 + tl else { continue }
                let topic = String(decoding: body[2..<(2 + tl)], as: UTF8.self)
                var off = 2 + tl
                if (h >> 1) & 3 > 0 { off += 2 }
                let payload = off <= body.count ? Data(body[off...]) : Data()
                onMessage(topic, payload)
            }
        }
    }

    private func lost() {
        if closing || !connected { return }
        connected = false
        pingTimer?.cancel()
        conn?.cancel()
        onLost()
    }

    private func connectPacket() -> Data {
        var v = Data()
        Mqtt.str(&v, "MQTT"); v.append(4)
        var flags: UInt8 = 0x02
        if willTopic != nil { flags |= 0x04 }
        v.append(flags); v.append(0); v.append(30)
        Mqtt.str(&v, clientId)
        if let w = willTopic { Mqtt.str(&v, w); Mqtt.bin(&v, willPayload) }
        return Mqtt.packet(0x10, v)
    }

    private static func packet(_ type: UInt8, _ body: Data) -> Data {
        var o = Data([type])
        var len = body.count
        repeat {
            var b = UInt8(len % 128); len /= 128
            if len > 0 { b |= 128 }
            o.append(b)
        } while len > 0
        o.append(body)
        return o
    }

    private static func str(_ o: inout Data, _ s: String) { bin(&o, Data(s.utf8)) }
    private static func bin(_ o: inout Data, _ b: Data) { o.append(UInt8(b.count >> 8)); o.append(UInt8(b.count & 255)); o.append(b) }
}
