package com.lightwars.ar

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Küçük, aynı Wi-Fi üzerinde çalışan 1v1 TCP odası.
 *
 * Protokol (satır tabanlı): `WELCOME` (host -> istemci) ve `HIT|BÖLGE` (isabet eden -> rakip).
 * Her telefon kendi canını kendisi tutar: isabet mesajını alan taraf hasarı kendine uygular.
 * Yalnızca oyun olayları gönderilir; kamera görüntüsü hiçbir zaman ağa çıkmaz.
 */
class LanMatchHost(@Volatile var onEvent: (LanEvent) -> Unit) {
    private val running = AtomicBoolean(false)
    private val clients = CopyOnWriteArraySet<Socket>()
    private val pool = Executors.newCachedThreadPool()
    // Ana thread'den çağrılan gönderimler NetworkOnMainThreadException verir; sıralı tek thread'de yazarız.
    private val writer = Executors.newSingleThreadExecutor()
    @Volatile private var server: ServerSocket? = null

    fun startHost(port: Int = 39872): Int {
        check(running.compareAndSet(false, true)) { "Oda zaten açık" }
        val socket = try {
            ServerSocket(port)
        } catch (e: Exception) {
            running.set(false)
            throw e
        }
        server = socket
        pool.execute {
            while (running.get()) {
                try {
                    val client = socket.accept()
                    clients.add(client)
                    pool.execute { handle(client) }
                    send(client, "WELCOME")
                    onEvent(LanEvent.PlayerJoined(client.inetAddress.hostAddress ?: "Oyuncu"))
                } catch (e: Exception) {
                    if (running.get()) onEvent(LanEvent.Error(e.message ?: "Bağlantı hatası"))
                }
            }
        }
        return socket.localPort
    }

    fun joinHost(host: String, port: Int = 39872) {
        check(running.compareAndSet(false, true)) { "Bağlantı zaten açık" }
        pool.execute {
            try {
                val socket = Socket()
                socket.connect(java.net.InetSocketAddress(InetAddress.getByName(host), port), 5000)
                clients.add(socket)
                handle(socket)
            } catch (e: Exception) {
                running.set(false)
                onEvent(LanEvent.Error(e.message ?: "Odaya bağlanılamadı"))
            }
        }
    }

    /** Rakibe isabet bildirir; hasarı rakip kendi telefonunda uygular. */
    fun reportHit(region: HitRegion) = broadcast("HIT|${region.name}")

    private fun handle(socket: Socket) {
        try {
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            while (running.get() && !socket.isClosed) {
                val line = reader.readLine() ?: break
                val parts = line.split('|')
                when {
                    parts[0] == "WELCOME" -> onEvent(LanEvent.Connected)
                    parts[0] == "HIT" && parts.size == 2 ->
                        runCatching { HitRegion.valueOf(parts[1]) }.getOrNull()?.let { onEvent(LanEvent.Hit(it)) }
                }
            }
            // Karşı taraf bağlantıyı kapattı.
            if (running.get()) onEvent(LanEvent.Error("Bağlantı kesildi"))
        } catch (e: Exception) {
            if (running.get()) onEvent(LanEvent.Error(e.message ?: "Bağlantı kesildi"))
        } finally {
            clients.remove(socket)
            runCatching { socket.close() }
        }
    }

    private fun send(socket: Socket, message: String) {
        try {
            writer.execute {
                try {
                    val out = BufferedWriter(OutputStreamWriter(socket.getOutputStream()))
                    out.write(message); out.newLine(); out.flush()
                } catch (e: Exception) {
                    if (running.get()) onEvent(LanEvent.Error(e.message ?: "Gönderim hatası"))
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            // Oda kapatıldı; gönderilecek bir şey kalmadı.
        }
    }

    private fun broadcast(message: String) = clients.forEach { send(it, message) }

    fun close() {
        running.set(false)
        runCatching { server?.close() }
        clients.forEach { runCatching { it.close() } }
        clients.clear()
        pool.shutdownNow()
        writer.shutdownNow()
    }
}

sealed class LanEvent {
    data object Connected : LanEvent()
    data class PlayerJoined(val address: String) : LanEvent()
    /** Rakip bize isabet etti; hasarı yerel cana uygula. */
    data class Hit(val region: HitRegion) : LanEvent()
    data class Error(val message: String) : LanEvent()
}
