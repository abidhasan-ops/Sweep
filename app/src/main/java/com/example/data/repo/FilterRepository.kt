package com.example.data.repo

import com.example.data.db.CustomFilterEntity
import com.example.data.db.ScanHistoryEntity
import com.example.data.db.SweepDao
import kotlinx.coroutines.flow.Flow

class FilterRepository(private val dao: SweepDao) {
    val customFilters: Flow<List<CustomFilterEntity>> = dao.observeCustomFilters()
    val scanHistory: Flow<List<ScanHistoryEntity>> = dao.observeHistory()
    val totalReclaimedBytes: Flow<Long> = dao.observeTotalReclaimed()

    suspend fun getEnabledFilters(): List<CustomFilterEntity> = dao.getEnabledCustomFilters()

    suspend fun addFilter(filter: CustomFilterEntity): Long = dao.insertCustomFilter(filter)

    suspend fun toggleFilter(filter: CustomFilterEntity, enabled: Boolean) {
        dao.updateCustomFilter(filter.copy(enabled = enabled))
    }

    suspend fun deleteFilter(filter: CustomFilterEntity) {
        dao.deleteCustomFilter(filter)
    }

    suspend fun recordCleanup(
        moduleId: String,
        modeUsed: String,
        itemsCleaned: Int,
        bytesReclaimed: Long,
    ) {
        if (itemsCleaned <= 0 && bytesReclaimed <= 0L) return
        dao.insertHistory(
            ScanHistoryEntity(
                moduleId = moduleId,
                modeUsed = modeUsed,
                itemsCleaned = itemsCleaned,
                bytesReclaimed = bytesReclaimed,
            ),
        )
    }
}
