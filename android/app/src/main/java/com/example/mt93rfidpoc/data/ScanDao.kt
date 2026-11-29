package com.example.mt93rfidpoc.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ScanDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(scan: ScanEntity): Long

    @Query("SELECT * FROM scans ORDER BY id DESC")
    fun observeAllScans(): Flow<List<ScanEntity>>

    @Query("SELECT * FROM scans WHERE synced = 0 ORDER BY id ASC")
    suspend fun getUnsyncedScans(): List<ScanEntity>

    @Query("UPDATE scans SET synced = 1 WHERE id = :scanId")
    suspend fun markAsSynced(scanId: Long)

    @Query("SELECT timestamp FROM scans WHERE epc = :epc ORDER BY id DESC LIMIT 1")
    suspend fun getLatestTimestampForEpc(epc: String): String?

    @Query("DELETE FROM scans")
    suspend fun deleteAll(): Int

    @Query("DELETE FROM scans WHERE synced = 1")
    suspend fun deleteSyncedScans(): Int
}
