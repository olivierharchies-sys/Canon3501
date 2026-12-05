package be.canonhub

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.resume

/**
 * Transfert des réglages vers un téléphone à proximité (même Wi-Fi).
 * L'émetteur s'annonce en mDNS et affiche un code à 6 chiffres ; le récepteur le saisit.
 * Données chiffrées AES-GCM avec une clé dérivée du code (PBKDF2) : un mauvais code échoue.
 */
object Transfer {
    private const val TYPE = "_canonhub._tcp."
    private const val MAGIC = 0x43485431 // "CHT1"
    private const val ITER = 120_000

    data class Peer(val name: String, val host: String, val port: Int)

    fun newCode(): String = "%06d".format(SecureRandom().nextInt(1_000_000))

    private fun key(code: String, salt: ByteArray): SecretKeySpec {
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val k = f.generateSecret(PBEKeySpec(code.toCharArray(), salt, ITER, 256)).encoded
        return SecretKeySpec(k, "AES")
    }

    private fun encrypt(code: String, data: ByteArray): Triple<ByteArray, ByteArray, ByteArray> {
        val rnd = SecureRandom()
        val salt = ByteArray(16).also(rnd::nextBytes)
        val iv = ByteArray(12).also(rnd::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(code, salt), GCMParameterSpec(128, iv))
        return Triple(salt, iv, c.doFinal(data))
    }

    private fun decrypt(code: String, salt: ByteArray, iv: ByteArray, data: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(code, salt), GCMParameterSpec(128, iv))
        return try { c.doFinal(data) } catch (e: AEADBadTagException) { error("code incorrect") }
    }

    /**
     * Émetteur : annonce l'appareil et envoie les réglages à chaque récepteur, jusqu'à annulation
     * ou [minutes] écoulées. [onSent] reçoit l'adresse du récepteur.
     */
    suspend fun send(ctx: Context, code: String, minutes: Int = 5, onSent: (String) -> Unit) = withContext(Dispatchers.IO) {
        val (salt, iv, payload) = encrypt(code, Backup.toJson(ctx).toString().toByteArray())
        val nsd = ctx.getSystemService(Context.NSD_SERVICE) as NsdManager
        ServerSocket(0).use { server ->
            server.soTimeout = 1000
            val info = NsdServiceInfo().apply {
                serviceName = "Canon G3000 – ${Build.MANUFACTURER} ${Build.MODEL}".take(60)
                serviceType = TYPE
                port = server.localPort
            }
            val reg = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(s: NsdServiceInfo) {}
                override fun onRegistrationFailed(s: NsdServiceInfo, e: Int) {}
                override fun onServiceUnregistered(s: NsdServiceInfo) {}
                override fun onUnregistrationFailed(s: NsdServiceInfo, e: Int) {}
            }
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, reg)
            try {
                val end = System.currentTimeMillis() + minutes * 60_000L
                while (isActive && System.currentTimeMillis() < end) {
                    val s = try { server.accept() } catch (_: SocketTimeoutException) { continue }
                    runCatching {
                        s.use {
                            it.soTimeout = 15_000
                            DataOutputStream(it.getOutputStream().buffered()).apply {
                                writeInt(MAGIC)
                                write(salt); write(iv)
                                writeInt(payload.size); write(payload)
                                flush()
                            }
                            // Accusé de réception (1 = appliqué, 0 = mauvais code) : facultatif.
                            runCatching { it.getInputStream().read() }
                        }
                    }.onSuccess { onSent(s.inetAddress.hostAddress ?: "?") }
                }
            } finally {
                runCatching { nsd.unregisterService(reg) }
            }
        }
    }

    /** Récepteur : appareils qui proposent leurs réglages sur le Wi-Fi. */
    @Suppress("DEPRECATION")
    suspend fun find(ctx: Context, seconds: Int = 5): List<Peer> {
        val nsd = ctx.getSystemService(Context.NSD_SERVICE) as NsdManager
        val wifi = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val lock = wifi.createMulticastLock("canonhub-transfer").apply { setReferenceCounted(false); acquire() }
        val found = mutableListOf<NsdServiceInfo>()
        val l = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(s: NsdServiceInfo) { synchronized(found) { found += s } }
            override fun onServiceLost(s: NsdServiceInfo) {}
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, e: Int) {}
            override fun onStopDiscoveryFailed(t: String, e: Int) {}
        }
        try {
            nsd.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, l)
            delay(seconds * 1000L)
        } finally {
            runCatching { nsd.stopServiceDiscovery(l) }
        }
        val out = mutableListOf<Peer>()
        for (s in synchronized(found) { found.toList() }.distinctBy { it.serviceName }) {
            val r = withTimeoutOrNull(3000) { resolve(nsd, s) } ?: continue
            val ip = r.host?.hostAddress ?: continue
            out += Peer(r.serviceName, ip, r.port)
        }
        runCatching { lock.release() }
        return out
    }

    @Suppress("DEPRECATION")
    private suspend fun resolve(nsd: NsdManager, s: NsdServiceInfo): NsdServiceInfo? =
        suspendCancellableCoroutine { c ->
            try {
                nsd.resolveService(s, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(si: NsdServiceInfo, e: Int) { if (c.isActive) c.resume(null) }
                    override fun onServiceResolved(si: NsdServiceInfo) { if (c.isActive) c.resume(si) }
                })
            } catch (_: Exception) { if (c.isActive) c.resume(null) }
        }

    /** Récepteur : télécharge et vérifie les réglages (rien n'est appliqué). */
    suspend fun receive(peer: Peer, code: String): JSONObject = withContext(Dispatchers.IO) {
        Socket().use { s ->
            s.connect(InetSocketAddress(peer.host, peer.port), 5000)
            s.soTimeout = 20_000
            val inp = DataInputStream(s.getInputStream().buffered())
            require(inp.readInt() == MAGIC) { "appareil incompatible" }
            val salt = ByteArray(16).also(inp::readFully)
            val iv = ByteArray(12).also(inp::readFully)
            val n = inp.readInt()
            require(n in 1..(20 shl 20)) { "données invalides" }
            val data = ByteArray(n).also(inp::readFully)
            val res = runCatching { decrypt(code.trim(), salt, iv, data) }
            runCatching { s.getOutputStream().apply { write(if (res.isSuccess) 1 else 0); flush() } }
            Backup.parse(res.getOrThrow().decodeToString())
        }
    }
}
