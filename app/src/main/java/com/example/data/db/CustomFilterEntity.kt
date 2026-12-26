package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "custom_filters")
data class CustomFilterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val pathPrefix: String,
    val extensionFilter: String = "", // comma separated e.g. "tmp,log"
    val regexPattern: String = "",
    val minAgeDays: Int = 0,
    val minSizeBytes: Long = 0L,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
)
