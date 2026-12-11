package com.ibraprogram.lasertag

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.concurrent.thread

/**
 * عميل MQTT 3.1.1 صغير جداً (QoS 0) — يتصل بسيرفر عام ومجاني بدون حساب.
 * كل غرفة = موضوع (Topic) خاص بكود الغرفة.
 */
class Mqtt(
    private val clientId: String,
    private val willTopic: String?,
    private val willPayload: ByteArray?,
    private val onMessage: (topic: String, payload: ByteArray, retained: Boolean) -> Unit,
    private val onLost: () -> Unit
) {
    companion object {
        val BROKERS = listOf("broker.emqx.io" to 1883, "broker.hivemq.com" to 1883, "test.mosquitto.org" to 1883)
    }

    private var socket: Socket? = null
    private var out: OutputStream? = null
    @Volatile var connected = false
        private set
    @Volatile private var closing = false
    private var packetId = 1

    /** يجرب السيرفرات بالترتيب (بنفس الترتيب على كل الأجهزة حتى يلتقون). يرجع اسم السيرفر أو null. */
    fun connect(): String? {
        for ((host, port) in BROKERS) {
            try {
                val s = Socket()
                s.tcpNoDelay = true
                s.connect(InetSocketAddress(host, port), 5000)
                s.soTimeout = 8000
                val o = s.getOutputStream()
                val inp = DataInputStream(s.getInputStream())
                o.write(connectPacket()); o.flush()
                val h = inp.readUnsignedByte()
                val len = readLen(inp)
                val body = ByteArray(len); inp.readFully(body)
                if (h != 0x20 || len < 2 || body[1].toInt() != 0) { s.close(); continue }
                s.soTimeout = 0
                socket = s; out = o; connected = true
                thread(name = "mqtt-read", isDaemon = true) { readLoop(inp) }
                thread(name = "mqtt-ping", isDaemon = true) { pingLoop() }
                return host
            } catch (_: Exception) { }
        }
        return null
    }

    private fun connectPacket(): ByteArray {
        val v = ByteArrayOutputStream()
        str(v, "MQTT"); v.write(4)
        var flags = 0x02 // clean session
        if (willTopic != null) flags = flags or 0x04
        v.write(flags)
        v.write(0); v.write(30) // keep alive 30s
        str(v, clientId)
        if (willTopic != null) { str(v, willTopic); bin(v, willPayload ?: ByteArray(0)) }
        return packet(0x10, v.toByteArray())
    }

    fun subscribe(topic: String) {
        val v = ByteArrayOutputStream()
        val id = packetId++
        v.write(id shr 8); v.write(id and 255)
        str(v, topic); v.write(0)
        send(packet(0x82, v.toByteArray()))
    }

    fun publish(topic: String, payload: ByteArray, retain: Boolean = false) {
        val v = ByteArrayOutputStream()
        str(v, topic); v.write(payload)
        send(packet(if (retain) 0x31 else 0x30, v.toByteArray()))
    }

    fun publish(topic: String, text: String, retain: Boolean = false) = publish(topic, text.toByteArray(Charsets.UTF_8), retain)

    fun close() {
        closing = true
        try { send(byteArrayOf(0xE0.toByte(), 0)) } catch (_: Exception) {}
        try { socket?.close() } catch (_: Exception) {}
        connected = false
    }

    private fun send(p: ByteArray) {
        val o = out ?: return
        try {
            synchronized(o) { o.write(p); o.flush() }
        } catch (_: Exception) { lost() }
    }

    private fun readLoop(inp: DataInputStream) {
        try {
            while (!closing) {
                val h = inp.readUnsignedByte()
                val len = readLen(inp)
                val body = ByteArray(len); inp.readFully(body)
                if ((h and 0xF0) == 0x30) {
                    val tl = ((body[0].toInt() and 255) shl 8) or (body[1].toInt() and 255)
                    val topic = String(body, 2, tl, Charsets.UTF_8)
                    var off = 2 + tl
                    val qos = (h shr 1) and 3
                    if (qos > 0) off += 2
                    val payload = body.copyOfRange(off, body.size)
                    try { onMessage(topic, payload, (h and 1) == 1) } catch (_: Exception) {}
                }
            }
        } catch (_: Exception) { lost() }
    }

    private fun pingLoop() {
        while (!closing && connected) {
            try { Thread.sleep(15000) } catch (_: InterruptedException) { return }
            if (!closing) send(byteArrayOf(0xC0.toByte(), 0))
        }
    }

    private fun lost() {
        if (closing || !connected) return
        connected = false
        try { socket?.close() } catch (_: Exception) {}
        onLost()
    }

    private fun readLen(inp: DataInputStream): Int {
        var mul = 1; var value = 0
        while (true) {
            val b = inp.readUnsignedByte()
            value += (b and 127) * mul
            if (b and 128 == 0) return value
            mul *= 128
            if (mul > 128 * 128 * 128) throw IllegalStateException("bad length")
        }
    }

    private fun packet(type: Int, body: ByteArray): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(type)
        var len = body.size
        do {
            var b = len % 128; len /= 128
            if (len > 0) b = b or 128
            o.write(b)
        } while (len > 0)
        o.write(body)
        return o.toByteArray()
    }

    private fun str(o: ByteArrayOutputStream, s: String) = bin(o, s.toByteArray(Charsets.UTF_8))
    private fun bin(o: ByteArrayOutputStream, b: ByteArray) { o.write(b.size shr 8); o.write(b.size and 255); o.write(b) }
}
