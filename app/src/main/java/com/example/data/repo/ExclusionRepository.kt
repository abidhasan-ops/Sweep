package com.example.data.repo

import com.example.data.db.ExclusionEntity
import com.example.data.db.ExclusionType
import com.example.data.db.SweepDao
import kotlinx.coroutines.flow.Flow

/**
 * Provides Exclusion matching queried by every scanner before flagging any path or package.
 */
class ExclusionMatcher(private val rules: List<ExclusionEntity>) {
    private val pathPrefixes: List<String> = rules
        .filter { it.enabled && it.exclusionType == ExclusionType.PATH }
        .map { it.pattern.trimEnd('/') }
        .filter { it.isNotEmpty() }

    private val excludedPackages: Set<String> = rules
        .filter { it.enabled && it.exclusionType == ExclusionType.PACKAGE }
        .map { it.pattern.trim() }
        .filter { it.isNotEmpty() }
        .toSet()

    private val regexes: List<Regex> = rules
        .filter { it.enabled && it.exclusionType == ExclusionType.REGEX }
        .mapNotNull {
            try {
                Regex(it.pattern, RegexOption.IGNORE_CASE)
            } catch (_: Exception) {
                null
            }
        }

    fun isPathExcluded(path: String): Boolean {
        val clean = path.trimEnd('/')
        if (pathPrefixes.any { prefix -> clean == prefix || clean.startsWith("$prefix/") }) {
            return true
        }
        return regexes.any { it.containsMatchIn(clean) }
    }

    fun isPackageExcluded(packageName: String): Boolean {
        if (packageName in excludedPackages) return true
        return regexes.any { it.containsMatchIn(packageName) }
    }
}

class ExclusionRepository(private val dao: SweepDao) {
    val exclusions: Flow<List<ExclusionEntity>> = dao.observeExclusions()

    suspend fun getMatcher(): ExclusionMatcher {
        return ExclusionMatcher(dao.getEnabledExclusions())
    }

    suspend fun addExclusion(
        type: ExclusionType,
        pattern: String,
        label: String = "",
    ): Long {
        return dao.insertExclusion(
            ExclusionEntity(
                type = type.name,
                pattern = pattern.trim(),
                label = label.trim(),
            ),
        )
    }

    suspend fun toggleExclusion(entity: ExclusionEntity, enabled: Boolean) {
        dao.updateExclusion(entity.copy(enabled = enabled))
    }

    suspend fun deleteExclusion(id: Long) {
        dao.deleteExclusionById(id)
    }
}
