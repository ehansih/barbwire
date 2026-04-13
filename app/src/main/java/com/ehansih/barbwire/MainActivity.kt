package com.ehansih.barbwire

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.ehansih.barbwire.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val handler = Handler(Looper.getMainLooper())
    private var isRunning = false
    private val VPN_REQUEST_CODE = 1001

    private val statsUpdater = object : Runnable {
        override fun run() {
            updateStats()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnToggle.setOnClickListener { toggleVpn() }
        binding.btnUpdateList.setOnClickListener { updateBlocklist() }
    }

    override fun onResume() {
        super.onResume()
        isRunning = AdBlockVpnService.instance != null
        updateUI()
        handler.post(statsUpdater)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(statsUpdater)
    }

    private fun toggleVpn() {
        if (isRunning) {
            stopVpn()
        } else {
            requestVpnPermission()
        }
    }

    private fun requestVpnPermission() {
        val intent = VpnService.prepare(this)
        if (intent != null) {
            startActivityForResult(intent, VPN_REQUEST_CODE)
        } else {
            startVpn()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == VPN_REQUEST_CODE && resultCode == Activity.RESULT_OK) {
            startVpn()
        }
    }

    private fun startVpn() {
        val intent = Intent(this, AdBlockVpnService::class.java)
            .setAction(AdBlockVpnService.ACTION_START)
        startForegroundService(intent)
        isRunning = true
        updateUI()
    }

    private fun stopVpn() {
        val intent = Intent(this, AdBlockVpnService::class.java)
            .setAction(AdBlockVpnService.ACTION_STOP)
        startService(intent)
        isRunning = false
        updateUI()
    }

    private fun updateBlocklist() {
        AdBlockVpnService.instance?.blocklistManager?.updateBlocklistFromNetwork()
        binding.tvStatus.text = "Updating blocklist..."
    }

    private fun updateStats() {
        val svc = AdBlockVpnService.instance
        if (svc != null) {
            val blocked = svc.blocklistManager.getBlockedCount()
            val domains = svc.blocklistManager.getDomainCount()
            binding.tvAdsBlocked.text = blocked.toString()
            binding.tvDomainsLoaded.text = "$domains domains"
        }
    }

    private fun updateUI() {
        if (isRunning) {
            binding.btnToggle.text = "Turn Off"
            binding.btnToggle.setBackgroundColor(getColor(R.color.red))
            binding.tvStatus.text = "Active — blocking ads"
            binding.ivShield.setColorFilter(getColor(R.color.green))
            binding.statsCard.visibility = View.VISIBLE
        } else {
            binding.btnToggle.text = "Turn On"
            binding.btnToggle.setBackgroundColor(getColor(R.color.green))
            binding.tvStatus.text = "Inactive"
            binding.ivShield.setColorFilter(getColor(R.color.grey))
            binding.statsCard.visibility = View.GONE
        }
    }
}
