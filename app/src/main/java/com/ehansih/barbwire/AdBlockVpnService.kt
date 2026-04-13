package com.ehansih.barbwire

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

class AdBlockVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null
    @Volatile private var running = false
    lateinit var blocklistManager: BlocklistManager

    companion object {
        private const val TAG = "BarbWireVPN"
        const val NOTIFICATION_ID = 100
        const val CHANNEL_ID = "barbwire_channel"
        const val ACTION_START = "com.ehansih.barbwire.START"
        const val ACTION_STOP = "com.ehansih.barbwire.STOP"
        const val VPN_ADDRESS = "10.0.0.1"
        const val VPN_PREFIX = 32
        const val UPSTREAM_DNS = "1.1.1.1"
        const val DNS_PORT = 53
        const val DNS_TIMEOUT_MS = 3000
        var instance: AdBlockVpnService? = null
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        blocklistManager = BlocklistManager(this)
        blocklistManager.loadBlocklist()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return when (intent?.action) {
            ACTION_STOP -> {
                stopVpn()
                START_NOT_STICKY
            }
            else -> {
                if (!running) startVpn()
                START_STICKY
            }
        }
    }

    private fun startVpn() {
        setupNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification("Active — blocking ads"))

        val builder = Builder()
            .setSession("BarbWire")
            .addAddress(VPN_ADDRESS, VPN_PREFIX)
            .addDnsServer(VPN_ADDRESS)
            .addRoute(VPN_ADDRESS, VPN_PREFIX)
            .setMtu(1500)
            .setBlocking(false)

        // Exclude this app to prevent loops
        try { builder.addDisallowedApplication(packageName) } catch (_: Exception) {}

        vpnInterface = builder.establish() ?: run {
            Log.e(TAG, "Failed to establish VPN interface")
            stopSelf()
            return
        }

        running = true
        Thread({ runVpnLoop() }, "BarbWire-VPN").start()
        Log.d(TAG, "VPN started, blocking with ${blocklistManager.getDomainCount()} domains")
    }

    private fun runVpnLoop() {
        val vpnFd = vpnInterface?.fileDescriptor ?: return
        val inputStream = FileInputStream(vpnFd)
        val outputStream = FileOutputStream(vpnFd)
        val packet = ByteArray(32767)

        while (running) {
            try {
                val length = inputStream.read(packet)
                if (length <= 0) continue

                val data = packet.copyOf(length)
                if (isDnsQuery(data)) {
                    handleDnsQuery(data, outputStream)
                }
            } catch (e: Exception) {
                if (running) Log.e(TAG, "VPN loop error", e)
            }
        }

        try { inputStream.close() } catch (_: Exception) {}
        try { outputStream.close() } catch (_: Exception) {}
    }

    private fun isDnsQuery(data: ByteArray): Boolean {
        if (data.size < 28) return false
        val ipProto = data[9].toInt() and 0xFF
        if (ipProto != 17) return false // Must be UDP
        val dstPort = ((data[22].toInt() and 0xFF) shl 8) or (data[23].toInt() and 0xFF)
        return dstPort == DNS_PORT
    }

    private fun handleDnsQuery(data: ByteArray, output: FileOutputStream) {
        val domain = DnsPacketProcessor.extractDomain(data) ?: return

        val response = if (blocklistManager.isBlocked(domain)) {
            Log.d(TAG, "Blocked: $domain")
            DnsPacketProcessor.buildNxdomainResponse(data)
        } else {
            forwardToUpstream(data)
        }

        response?.let {
            synchronized(output) {
                try { output.write(it) } catch (e: Exception) { Log.e(TAG, "Write error", e) }
            }
        }
    }

    private fun forwardToUpstream(data: ByteArray): ByteArray? {
        return try {
            val dnsPayload = data.copyOfRange(28, data.size)
            val socket = DatagramSocket()
            protect(socket)
            socket.soTimeout = DNS_TIMEOUT_MS

            val upstream = InetAddress.getByName(UPSTREAM_DNS)
            socket.send(DatagramPacket(dnsPayload, dnsPayload.size, upstream, DNS_PORT))

            val buf = ByteArray(4096)
            val resp = DatagramPacket(buf, buf.size)
            socket.receive(resp)
            socket.close()

            DnsPacketProcessor.wrapDnsResponse(data, buf.copyOf(resp.length))
        } catch (e: Exception) {
            Log.e(TAG, "Upstream DNS error", e)
            null
        }
    }

    private fun stopVpn() {
        running = false
        try { vpnInterface?.close() } catch (_: Exception) {}
        vpnInterface = null
        stopForeground(true)
        stopSelf()
        Log.d(TAG, "VPN stopped")
    }

    override fun onRevoke() {
        stopVpn()
        super.onRevoke()
    }

    override fun onDestroy() {
        running = false
        instance = null
        super.onDestroy()
    }

    private fun setupNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "BarbWire",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "BarbWire ad blocking service"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, AdBlockVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("BarbWire")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .setContentIntent(openIntent)
                .addAction(android.R.drawable.ic_delete, "Stop", stopIntent)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("BarbWire")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .setContentIntent(openIntent)
                .addAction(android.R.drawable.ic_delete, "Stop", stopIntent)
                .setOngoing(true)
                .build()
        }
    }
}
