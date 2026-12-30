package com.myphone.guardian.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "scan_history")
data class ScanHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val timestamp: Long,
    val totalAppsScanned: Int,
    val riskyAppsCount: Int,
    val criticalAppsCount: Int,
    val highAppsCount: Int,
    val mediumAppsCount: Int
)
