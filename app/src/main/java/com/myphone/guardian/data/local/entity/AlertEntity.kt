package com.myphone.guardian.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class AlertSeverity {
    INFO,
    WARNING,
    CRITICAL
}

enum class AlertCategory {
    SCAN,
    CALL,
    PHISHING,
    OVERLAY
}

@Entity(tableName = "alerts")
data class AlertEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val description: String,
    val severity: String,
    val category: String,
    val timestamp: Long
)
