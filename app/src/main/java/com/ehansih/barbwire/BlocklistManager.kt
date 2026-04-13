package com.ehansih.barbwire

import android.content.Context
import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.URL
import java.util.concurrent.atomic.AtomicLong

class BlocklistManager(private val context: Context) {

    private val blockedDomains = HashSet<String>(100000)
    private val adsBlockedCount = AtomicLong(0)

    companion object {
        private const val TAG = "BlocklistManager"
        private const val BLOCKLIST_URL =
            "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts"
        private const val PREFS_NAME = "barbwire_prefs"
        private const val KEY_LAST_UPDATE = "last_update"
    }

    fun loadBlocklist() {
        Thread {
            try {
                loadBundledBlocklist()
                Log.d(TAG, "Loaded ${blockedDomains.size} domains from bundled list")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load bundled blocklist", e)
            }
        }.start()
    }

    private fun loadBundledBlocklist() {
        val inputStream = context.assets.open("blocklist.txt")
        val reader = BufferedReader(InputStreamReader(inputStream))
        reader.useLines { lines ->
            lines.forEach { line ->
                parseLine(line)
            }
        }
    }

    fun updateBlocklistFromNetwork() {
        Thread {
            try {
                val connection = URL(BLOCKLIST_URL).openConnection()
                connection.connectTimeout = 10000
                connection.readTimeout = 30000
                val reader = BufferedReader(InputStreamReader(connection.getInputStream()))
                val newDomains = HashSet<String>(150000)
                reader.useLines { lines ->
                    lines.forEach { line ->
                        val domain = parseHostsLine(line)
                        if (domain != null) newDomains.add(domain)
                    }
                }
                synchronized(blockedDomains) {
                    blockedDomains.clear()
                    blockedDomains.addAll(newDomains)
                }
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                prefs.edit().putLong(KEY_LAST_UPDATE, System.currentTimeMillis()).apply()
                Log.d(TAG, "Updated blocklist: ${blockedDomains.size} domains")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to update blocklist from network", e)
            }
        }.start()
    }

    private fun parseLine(line: String) {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return
        blockedDomains.add(trimmed.lowercase())
    }

    private fun parseHostsLine(line: String): String? {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return null
        val parts = trimmed.split("\\s+".toRegex())
        if (parts.size < 2) return null
        if (parts[0] != "0.0.0.0" && parts[0] != "127.0.0.1") return null
        val domain = parts[1].lowercase()
        if (domain == "localhost" || domain == "0.0.0.0" || domain == "127.0.0.1") return null
        return domain
    }

    fun isBlocked(domain: String): Boolean {
        val lower = domain.lowercase().trimEnd('.')
        if (blockedDomains.contains(lower)) {
            adsBlockedCount.incrementAndGet()
            return true
        }
        // Check parent domains (e.g. sub.ads.example.com → ads.example.com)
        var dotIndex = lower.indexOf('.')
        while (dotIndex != -1) {
            val parent = lower.substring(dotIndex + 1)
            if (blockedDomains.contains(parent)) {
                adsBlockedCount.incrementAndGet()
                return true
            }
            dotIndex = lower.indexOf('.', dotIndex + 1)
        }
        return false
    }

    fun getBlockedCount(): Long = adsBlockedCount.get()

    fun getDomainCount(): Int = synchronized(blockedDomains) { blockedDomains.size }

    fun resetCount() = adsBlockedCount.set(0)
}
