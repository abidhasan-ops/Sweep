package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class ExclusionType(val label: String) {
    PATH("Path"),
    PACKAGE("App Package"),
    REGEX("Regex Pattern"),
}

@Entity(tableName = "exclusions")
data class ExclusionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val type: String, // PATH, PACKAGE, REGEX
    val pattern: String,
    val label: String = "",
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
) {
    val exclusionType: ExclusionType
        get() = try {
            ExclusionType.valueOf(type)
        } catch (_: Exception) {
            ExclusionType.PATH
        }
}
