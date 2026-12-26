package com.example.core.fs

data class FileEntry(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val childCount: Int = 0,
    val source: FileSource = FileSource.STANDARD,
)

enum class FileSource {
    STANDARD,
    SHIZUKU,
    ROOT,
}
