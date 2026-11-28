package com.example.mt93rfidpoc.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "scans")
data class ScanEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val epc: String,
    val timestamp: String,
    val deviceId: String,
    val type: String,
    val synced: Boolean = false
)
