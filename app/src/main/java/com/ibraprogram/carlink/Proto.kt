package com.ibraprogram.carlink

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.Socket
import java.nio.ByteBuffer

/**
 * Simple framed protocol over one TCP socket.
 * Every message = [type: 1 byte][length: 4 bytes][payload].
 * The car screen (receiver) listens, the phone (sender) connects.
 */
object Proto {
    const val PORT = 8787
    const val SERVICE_TYPE = "_ibracarlink._tcp."

    const val T_HELLO = 1   // receiver -> sender : screenW(int), screenH(int), name(utf8)
    const val T_CONFIG = 2  // sender -> receiver : videoW(int), videoH(int), phoneName(utf8)
    const val T_FRAME = 3   // sender -> receiver : flags(int), ptsUs(long), h264 data
    const val T_TOUCH = 4   // receiver -> sender : action(int), x(float 0..1), y(float 0..1)
    const val T_KEY = 5     // receiver -> sender : key(int)
    const val T_SYNC = 6    // receiver -> sender : please send a key frame
    const val T_PING = 7

    const val TOUCH_DOWN = 0
    const val TOUCH_UP = 1
    const val TOUCH_MOVE = 2

    const val KEY_BACK = 1
    const val KEY_HOME = 2
    const val KEY_RECENTS = 3

    const val FLAG_KEY_FRAME = 1
    const val FLAG_CODEC_CONFIG = 2

    fun localIPv4(): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        try {
            for (nif in NetworkInterface.getNetworkInterfaces() ?: return out) {
                if (!nif.isUp || nif.isLoopback) continue
                for (a in nif.inetAddresses) {
                    if (a is Inet4Address && !a.isLoopbackAddress) {
                        out.add(nif.name to (a.hostAddress ?: continue))
                    }
                }
            }
        } catch (_: Exception) {
        }
        // Wi-Fi / hotspot interfaces first
        return out.sortedBy { (n, _) -> if (n.startsWith("wlan") || n.startsWith("ap") || n.startsWith("swlan")) 0 else 1 }
    }
}

class Channel(val socket: Socket) {
    private val input = DataInputStream(BufferedInputStream(socket.getInputStream(), 1 shl 16))
    private val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), 1 shl 16))
    private var frameBuf = ByteArray(256 * 1024)

    @Synchronized
    fun send(type: Int, payload: ByteArray) {
        output.writeByte(type)
        output.writeInt(payload.size)
        output.write(payload)
        output.flush()
    }

    @Synchronized
    fun sendFrame(flags: Int, ptsUs: Long, data: ByteBuffer, size: Int) {
        if (frameBuf.size < size) frameBuf = ByteArray(size + 64 * 1024)
        data.get(frameBuf, 0, size)
        output.writeByte(Proto.T_FRAME)
        output.writeInt(12 + size)
        output.writeInt(flags)
        output.writeLong(ptsUs)
        output.write(frameBuf, 0, size)
        output.flush()
    }

    /** Returns (type, payload). Blocks. */
    fun read(): Pair<Int, ByteArray> {
        val t = input.readUnsignedByte()
        val len = input.readInt()
        if (len < 0 || len > (32 shl 20)) throw IllegalStateException("bad length $len")
        val b = ByteArray(len)
        input.readFully(b)
        return t to b
    }

    fun close() {
        try { socket.close() } catch (_: Exception) {}
    }

    companion object {
        fun ints(vararg v: Int, text: String = ""): ByteArray {
            val t = text.toByteArray(Charsets.UTF_8)
            val bb = ByteBuffer.allocate(4 * v.size + t.size)
            v.forEach { bb.putInt(it) }
            bb.put(t)
            return bb.array()
        }

        fun touch(action: Int, x: Float, y: Float): ByteArray =
            ByteBuffer.allocate(12).putInt(action).putFloat(x).putFloat(y).array()

        fun textAfter(p: ByteArray, offset: Int): String =
            if (p.size > offset) String(p, offset, p.size - offset, Charsets.UTF_8) else ""
    }
}
