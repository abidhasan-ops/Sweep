package com.example.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SweepDao {
    // Exclusions
    @Query("SELECT * FROM exclusions ORDER BY createdAt DESC")
    fun observeExclusions(): Flow<List<ExclusionEntity>>

    @Query("SELECT * FROM exclusions WHERE enabled = 1")
    suspend fun getEnabledExclusions(): List<ExclusionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExclusion(entity: ExclusionEntity): Long

    @Update
    suspend fun updateExclusion(entity: ExclusionEntity)

    @Query("DELETE FROM exclusions WHERE id = :id")
    suspend fun deleteExclusionById(id: Long)

    // Custom SystemCleaner filters
    @Query("SELECT * FROM custom_filters ORDER BY createdAt DESC")
    fun observeCustomFilters(): Flow<List<CustomFilterEntity>>

    @Query("SELECT * FROM custom_filters WHERE enabled = 1")
    suspend fun getEnabledCustomFilters(): List<CustomFilterEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomFilter(filter: CustomFilterEntity): Long

    @Update
    suspend fun updateCustomFilter(filter: CustomFilterEntity)

    @Delete
    suspend fun deleteCustomFilter(filter: CustomFilterEntity)

    // Scan history
    @Query("SELECT * FROM scan_history ORDER BY timestamp DESC LIMIT 50")
    fun observeHistory(): Flow<List<ScanHistoryEntity>>

    @Query("SELECT COALESCE(SUM(bytesReclaimed), 0) FROM scan_history")
    fun observeTotalReclaimed(): Flow<Long>

    @Insert
    suspend fun insertHistory(entry: ScanHistoryEntity)
}
