package be.canonhub

import kotlinx.coroutines.delay
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer

/** Trames BJNP communes : impression (port 8611, version 1) et scan (port 8612, version 2). */
internal object BjnpWire {
    fun header(version: Int, cmd: Int, seq: Int, session: Int, len: Int): ByteArray =
        ByteBuffer.allocate(16).apply {
            put("BJNP".toByteArray()); put(version.toByte()); put(cmd.toByte())
            putShort(0.toShort()); putShort(seq.toShort()); putShort(session.toShort()); putInt(len)
        }.array()

    /** Champ texte UTF-16BE de taille fixe, terminé par deux zéros. */
    fun field(s: String, size: Int): ByteArray {
        val b = ByteArray(size)
        val u = s.toByteArray(Charsets.UTF_16BE)
        System.arraycopy(u, 0, b, 0, minOf(u.size, size - 2))
        return b
    }

    fun u16(d: ByteArray, i: Int) = ((d[i].toInt() and 0xFF) shl 8) or (d[i + 1].toInt() and 0xFF)

    /** Requête UDP → réponse brute. */
    fun udp(ip: String, port: Int, msg: ByteArray, timeout: Int, noReply: String): ByteArray =
        DatagramSocket().use { s ->
            s.soTimeout = timeout
            s.send(DatagramPacket(msg, msg.size, InetAddress.getByName(ip), port))
            val buf = ByteArray(2048)
            val p = DatagramPacket(buf, buf.size)
            try { s.receive(p) } catch (e: SocketTimeoutException) { throw IOException(noReply) }
            buf.copyOf(p.length)
        }

    /** Connexion TCP en [tries] essais (pause 500 ms, non bloquante). Null si toujours refusée. */
    suspend fun connect(ip: String, port: Int, tries: Int = 3): Pair<Socket?, Exception?> {
        var err: Exception? = null
        repeat(tries) {
            val s = Socket()
            try { s.connect(InetSocketAddress(ip, port), 3000); return s to null } catch (e: Exception) {
                err = e; runCatching { s.close() }; delay(500)
            }
        }
        return null to err
    }
}
