package com.example.mt93rfidpoc.rfid

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.nlscan.uhf.lib.TagInfo
import com.nlscan.uhf.lib.UHFManager
import com.nlscan.uhf.lib.UHFParams
import com.nlscan.uhf.lib.UHFReader
import java.util.UUID

/**
 * Handles UHF RFID tag capture on the Newland MT93-U using the Newland UHF SDK (UHFManager)
 * plus BroadcastReceiver fallback for UHF_RESULT_SEND / NScan intents.
 */
class RfidScannerManager(
    private val context: Context,
    private val onStatus: (message: String) -> Unit = {},
    private val onTagScanned: (epc: String) -> Unit
) {

    companion object {
        private const val TAG = "RfidScannerManager"
        private const val ACTION_UHF_RESULT_SEND = "android.intent.action.UHF_RESULT_SEND"
        private const val ACTION_NEWLAND_SCAN_RESULT = "nlscan.action.SCANNER_RESULT"
        private const val EPC_DEBOUNCE_MS = 1500L
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var uhfManager: UHFManager? = null
    private var isReceiverRegistered = false
    private var isPoweredOn = false
    private val recentEpcs = HashMap<String, Long>()

    var isScanning: Boolean = false
        private set

    private val tagInventoryListener = object : UHFManager.UHFTagInventoryListener() {
        override fun onReadingResult(tagInfos: Array<out TagInfo>?) {
            if (tagInfos == null || tagInfos.isEmpty()) return
            handleTagInfos(tagInfos)
        }
    }

    private val scanReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent == null) return

            if (intent.action == ACTION_UHF_RESULT_SEND) {
                val tagInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayExtra(UHFManager.EXTRA_TAG_INFO, TagInfo::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayExtra(UHFManager.EXTRA_TAG_INFO)
                }
                if (tagInfos != null) {
                    handleTagInfos(tagInfos.filterIsInstance<TagInfo>().toTypedArray())
                }
                return
            }

            // Fallback for barcode/wedge broadcasts
            val epc = intent.getStringExtra("SCAN_BARCODE1")
                ?: intent.getStringExtra("epc")
                ?: intent.getStringExtra("uhf_epc")
                ?: intent.getStringExtra("data")
                ?: intent.getStringExtra("SCAN_RESULT")

            if (!epc.isNullOrBlank()) {
                emitEpc(epc.trim().uppercase())
            }
        }
    }

    private fun handleTagInfos(tagInfos: Array<out TagInfo>) {
        for (tag in tagInfos) {
            try {
                val length = tag.Epclen.toInt()
                val epcBytes = when {
                    tag.EpcId != null && length > 0 && tag.EpcId.size >= length ->
                        tag.EpcId.copyOfRange(0, length)
                    tag.EpcId != null -> tag.EpcId
                    else -> continue
                }
                val epcHex = UHFReader.bytes_Hexstr(epcBytes)?.trim()?.uppercase()
                if (!epcHex.isNullOrEmpty()) {
                    emitEpc(epcHex)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error parsing TagInfo", e)
            }
        }
    }

    private fun emitEpc(epc: String) {
        val now = System.currentTimeMillis()
        synchronized(recentEpcs) {
            val lastSeen = recentEpcs[epc] ?: 0L
            if (now - lastSeen < EPC_DEBOUNCE_MS) return
            recentEpcs[epc] = now
        }
        mainHandler.post {
            onTagScanned(epc)
        }
    }

    /**
     * Call in Activity.onStart(). Powers on the MT93 UHF module and registers listeners.
     */
    fun register() {
        if (!isReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(ACTION_UHF_RESULT_SEND)
                addAction(ACTION_NEWLAND_SCAN_RESULT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(scanReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                context.registerReceiver(scanReceiver, filter)
            }
            isReceiverRegistered = true
        }

        try {
            if (uhfManager == null) {
                uhfManager = UHFManager.getInstance(context)
            }
            val mgr = uhfManager
            if (mgr == null) {
                mainHandler.post { onStatus("UHF hardware not detected (use SIMULATE TAG).") }
                return
            }

            if (!isPoweredOn) {
                val state = mgr.powerOn()
                Log.d(TAG, "powerOn state: $state")
                if (state == UHFReader.READER_STATE.OK_ERR) {
                    isPoweredOn = true
                    mgr.registerTagInventoryListener(tagInventoryListener)
                    mainHandler.post { onStatus("UHF Reader Ready. Pull trigger or tap START SCAN.") }
                } else {
                    mainHandler.post { onStatus("UHF powerOn failed: $state") }
                }
            } else {
                mgr.registerTagInventoryListener(tagInventoryListener)
            }
        } catch (e: Throwable) {
            Log.e(TAG, "UHF init error", e)
            mainHandler.post { onStatus("UHF init error: ${e.message}") }
        }
    }

    /**
     * Call in Activity.onStop(). Stops scanning and powers off the UHF module.
     */
    fun unregister() {
        if (isScanning) {
            stopScanning()
        }
        try {
            uhfManager?.unRegisterTagInventoryListener(tagInventoryListener)
            if (isPoweredOn) {
                uhfManager?.powerOff()
                isPoweredOn = false
            }
        } catch (e: Throwable) {
            Log.e(TAG, "UHF shutdown error", e)
        }

        if (isReceiverRegistered) {
            try {
                context.unregisterReceiver(scanReceiver)
            } catch (_: IllegalArgumentException) {
            }
            isReceiverRegistered = false
        }
    }

    /**
     * Starts continuous UHF tag inventory on the MT93.
     */
    fun startScanning(): Boolean {
        val mgr = uhfManager
        if (mgr == null || !isPoweredOn) {
            mainHandler.post { onStatus("UHF reader not ready.") }
            return false
        }

        return try {
            mgr.setParam(
                UHFParams.INV_CLEAR_CACHE.KEY,
                UHFParams.INV_CLEAR_CACHE.PARAM_INV_CLEAR_CACHE,
                "1"
            )
            val state = mgr.startTagInventory()
            Log.d(TAG, "startTagInventory state: $state")
            if (state == UHFReader.READER_STATE.OK_ERR) {
                isScanning = true
                true
            } else {
                mainHandler.post { onStatus("Start scan failed: $state") }
                false
            }
        } catch (e: Throwable) {
            Log.e(TAG, "startScanning error", e)
            mainHandler.post { onStatus("Scan error: ${e.message}") }
            false
        }
    }

    /**
     * Stops UHF tag inventory.
     */
    fun stopScanning() {
        isScanning = false
        try {
            val state = uhfManager?.stopTagInventory()
            Log.d(TAG, "stopTagInventory state: $state")
        } catch (e: Throwable) {
            Log.e(TAG, "stopScanning error", e)
        }
    }

    /**
     * Generates a realistic 16-char EPC tag for desk testing without physical RFID tags.
     */
    fun simulateTagScan() {
        val suffix = UUID.randomUUID().toString()
            .replace("-", "")
            .take(12)
            .uppercase()
        onTagScanned("E200$suffix")
    }
}
