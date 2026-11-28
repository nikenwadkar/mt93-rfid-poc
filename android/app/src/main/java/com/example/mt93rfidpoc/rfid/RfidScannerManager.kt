package com.example.mt93rfidpoc.rfid

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.util.Log
import java.util.UUID

/**
 * Handles RFID tag capture on the Newland MT93.
 *
 * Out of the box, this class uses an Intent-based BroadcastReceiver compatible with
 * Newland's NScan / UHF Wedge output (Broadcast mode).
 *
 * If you prefer direct hardware control via the Newland UHF SDK (.aar/.jar),
 * follow the TODO markers below to wire in the SDK's manager and inventory callback.
 */
class RfidScannerManager(
    private val context: Context,
    private val onTagScanned: (epc: String) -> Unit
) {

    companion object {
        private const val TAG = "RfidScannerManager"

        // Default Newland NScan / Wedge broadcast action & extra keys.
        // Verify these in the MT93's "Scan Settings" / "UHF Wedge" app on the device.
        const val ACTION_NEWLAND_SCAN_RESULT = "nlscan.action.SCANNER_RESULT"
        const val ACTION_NEWLAND_UHF_RESULT = "com.nlscan.uhf.ACTION_TAG_SCANNED"

        // Trigger actions for software-initiated scan (optional, depending on MT93 Wedge config)
        const val ACTION_START_SCAN = "nlscan.action.SCAN_TRIG"
        const val ACTION_STOP_SCAN = "nlscan.action.STOP_SCAN"
    }

    private var isReceiverRegistered = false
    var isScanning: Boolean = false
        private set

    private val scanReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent == null) return

            // Newland NScan / UHF Wedge commonly puts the EPC or barcode string in one of these extras:
            val epc = intent.getStringExtra("SCAN_BARCODE1")
                ?: intent.getStringExtra("epc")
                ?: intent.getStringExtra("uhf_epc")
                ?: intent.getStringExtra("data")
                ?: intent.getStringExtra("SCAN_RESULT")

            if (!epc.isNullOrBlank()) {
                val cleaned = epc.trim().uppercase()
                Log.d(TAG, "Received tag via Intent: $cleaned")
                onTagScanned(cleaned)
            } else {
                Log.w(TAG, "Broadcast received (${intent.action}) without recognized EPC extra.")
            }
        }
    }

    /**
     * Call in Activity.onStart() or onResume().
     */
    fun register() {
        if (!isReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(ACTION_NEWLAND_SCAN_RESULT)
                addAction(ACTION_NEWLAND_UHF_RESULT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(scanReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                context.registerReceiver(scanReceiver, filter)
            }
            isReceiverRegistered = true
            Log.d(TAG, "RFID BroadcastReceiver registered.")
        }

        // TODO: NEWLAND UHF SDK INTEGRATION (Step 1 - Initialize SDK)
        // Example:
        // uhfManager = UhfManager.getInstance()
        // uhfManager?.open(context)
        // uhfManager?.setPower(30) // dBm (e.g. 5..30)
    }

    /**
     * Call in Activity.onStop() or onPause().
     */
    fun unregister() {
        if (isScanning) {
            stopScanning()
        }
        if (isReceiverRegistered) {
            try {
                context.unregisterReceiver(scanReceiver)
            } catch (_: IllegalArgumentException) {
            }
            isReceiverRegistered = false
            Log.d(TAG, "RFID BroadcastReceiver unregistered.")
        }

        // TODO: NEWLAND UHF SDK INTEGRATION (Step 4 - Release SDK)
        // Example:
        // uhfManager?.close()
    }

    /**
     * Starts UHF inventory / triggers the MT93 scanner.
     */
    fun startScanning() {
        isScanning = true

        // Option A (Intent Wedge): Ask NScan / Wedge to trigger a read
        context.sendBroadcast(Intent(ACTION_START_SCAN))

        // TODO: NEWLAND UHF SDK INTEGRATION (Step 2 - Start Inventory)
        // Replace or supplement the broadcast above with direct SDK inventory:
        // uhfManager?.startInventory { tagInfo ->
        //     val epcHex = tagInfo.epcHexString?.trim()?.uppercase()
        //     if (!epcHex.isNullOrEmpty()) {
        //         onTagScanned(epcHex)
        //     }
        // }
    }

    /**
     * Stops UHF inventory.
     */
    fun stopScanning() {
        isScanning = false

        // Option A (Intent Wedge):
        context.sendBroadcast(Intent(ACTION_STOP_SCAN))

        // TODO: NEWLAND UHF SDK INTEGRATION (Step 3 - Stop Inventory)
        // Example:
        // uhfManager?.stopInventory()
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
