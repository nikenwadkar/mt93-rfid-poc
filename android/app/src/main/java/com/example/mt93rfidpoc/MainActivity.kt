package com.example.mt93rfidpoc

import android.content.Context
import android.os.Bundle
import android.view.KeyEvent
import android.widget.ArrayAdapter
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.mt93rfidpoc.data.AppDatabase
import com.example.mt93rfidpoc.data.ScanEntity
import com.example.mt93rfidpoc.databinding.ActivityMainBinding
import com.example.mt93rfidpoc.network.ScanApiClient
import com.example.mt93rfidpoc.rfid.RfidScannerManager
import com.example.mt93rfidpoc.ui.ScanAdapter
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class MainActivity : AppCompatActivity() {

    companion object {
        private const val PREFS_NAME = "mt93_rfid_prefs"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_DEVICE_ID = "device_id"

        // Fixed backend URL pointing to your Vercel custom domain
        private const val DEFAULT_SERVER_URL = "https://rfid.keni.world"
        private const val DEFAULT_DEVICE_ID = "MT93-001"
        private const val DUPLICATE_COOLDOWN_MS = 5 * 60 * 1000L // 5 minutes
    }

    private lateinit var binding: ActivityMainBinding
    private lateinit var scanAdapter: ScanAdapter
    private lateinit var scannerManager: RfidScannerManager
    private val scanDao by lazy { AppDatabase.getInstance(this).scanDao() }
    private val prefs by lazy { getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    private val isoFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupInputs()
        setupRecyclerView()
        setupScanner()
        setupButtons()
        observeScans()
    }

    override fun onStart() {
        super.onStart()
        scannerManager.register()
    }

    override fun onStop() {
        super.onStop()
        scannerManager.unregister()
        updateScanButtonState()
    }

    /**
     * Optional: Support MT93 physical pistol-grip / side-scan hardware keycodes
     * when using direct SDK mode.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        // Common Newland handheld trigger keycodes (verify on your MT93 unit)
        if (keyCode == KeyEvent.KEYCODE_F9 || keyCode == KeyEvent.KEYCODE_F10 || keyCode == 293) {
            if (event?.repeatCount == 0 && !scannerManager.isScanning) {
                scannerManager.startScanning()
                updateScanButtonState()
                binding.tvStatus.text = "Scanning (trigger held)..."
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_F9 || keyCode == KeyEvent.KEYCODE_F10 || keyCode == 293) {
            if (scannerManager.isScanning) {
                scannerManager.stopScanning()
                updateScanButtonState()
                binding.tvStatus.text = "Scan stopped."
            }
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun setupInputs() {
        binding.etServerUrl.setText(prefs.getString(KEY_SERVER_URL, DEFAULT_SERVER_URL))
        binding.etDeviceId.setText(prefs.getString(KEY_DEVICE_ID, DEFAULT_DEVICE_ID))

        val types = listOf("Box", "Pallet", "Item", "Asset")
        val typeAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, types).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        binding.spinnerType.adapter = typeAdapter
    }

    private fun setupRecyclerView() {
        scanAdapter = ScanAdapter()
        binding.rvScans.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = scanAdapter
        }
    }

    private fun setupScanner() {
        scannerManager = RfidScannerManager(
            context = this,
            onStatus = { message ->
                binding.tvStatus.text = message
            },
            onTagScanned = { epc ->
                saveScannedTag(epc)
            }
        )
    }

    private fun setupButtons() {
        binding.btnToggleScan.setOnClickListener {
            if (scannerManager.isScanning) {
                scannerManager.stopScanning()
                binding.tvStatus.text = "Scanner stopped."
            } else {
                if (scannerManager.startScanning()) {
                    binding.tvStatus.text = "Scanning for UHF RFID tags..."
                }
            }
            updateScanButtonState()
        }

        binding.btnSimulateScan.setOnClickListener {
            scannerManager.simulateTagScan()
        }

        binding.btnSync.setOnClickListener {
            syncUnsyncedScans()
        }

        binding.btnClearLocal.setOnClickListener {
            lifecycleScope.launch {
                scanDao.deleteAll()
                binding.tvStatus.text = "Local list cleared."
            }
        }
    }

    private fun updateScanButtonState() {
        if (scannerManager.isScanning) {
            binding.btnToggleScan.text = "STOP SCAN"
        } else {
            binding.btnToggleScan.text = "START SCAN"
        }
    }

    private fun saveScannedTag(epc: String) {
        val deviceId = binding.etDeviceId.text.toString().trim().ifEmpty { DEFAULT_DEVICE_ID }
        val type = binding.spinnerType.selectedItem?.toString() ?: "Box"
        val now = LocalDateTime.now()
        val timestamp = now.format(isoFormatter)

        prefs.edit().putString(KEY_DEVICE_ID, deviceId).apply()

        lifecycleScope.launch {
            val latestTs = scanDao.getLatestTimestampForEpc(epc)
            if (latestTs != null) {
                val lastTime = runCatching { LocalDateTime.parse(latestTs, isoFormatter) }.getOrNull()
                if (lastTime != null && Duration.between(lastTime, now).toMillis() < DUPLICATE_COOLDOWN_MS) {
                    binding.tvStatus.text = "Duplicate skipped (<5 min): $epc"
                    return@launch
                }
            }
            val entity = ScanEntity(
                epc = epc,
                timestamp = timestamp,
                deviceId = deviceId,
                type = type,
                synced = false
            )
            scanDao.insert(entity)
            binding.tvStatus.text = "Captured: $epc"
        }
    }

    private fun observeScans() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                scanDao.observeAllScans().collect { scans ->
                    scanAdapter.submitList(scans)
                    val pendingCount = scans.count { !it.synced }
                    binding.btnSync.text = "SYNC TO SERVER ($pendingCount PENDING)"
                    binding.btnSync.isEnabled = pendingCount > 0
                }
            }
        }
    }

    private fun syncUnsyncedScans() {
        val serverUrl = binding.etServerUrl.text.toString().trim()
        if (serverUrl.isEmpty()) {
            binding.tvStatus.text = "Enter a valid Server URL first."
            return
        }

        prefs.edit().putString(KEY_SERVER_URL, serverUrl).apply()

        lifecycleScope.launch {
            binding.btnSync.isEnabled = false
            val unsynced = scanDao.getUnsyncedScans()
            if (unsynced.isEmpty()) {
                binding.tvStatus.text = "Nothing to sync."
                return@launch
            }

            binding.tvStatus.text = "Syncing ${unsynced.size} scan(s)..."
            var successCount = 0
            var failCount = 0
            var lastError = ""

            for (scan in unsynced) {
                val result = ScanApiClient.postScan(serverUrl, scan)
                if (result.success) {
                    scanDao.markAsSynced(scan.id)
                    successCount++
                } else {
                    failCount++
                    lastError = result.message
                }
            }

            binding.tvStatus.text = if (failCount == 0) {
                "Synced $successCount scan(s) to server."
            } else {
                "Synced $successCount, failed $failCount ($lastError)"
            }
            binding.btnSync.isEnabled = failCount > 0
        }
    }
}
