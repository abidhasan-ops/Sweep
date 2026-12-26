package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        ExclusionEntity::class,
        CustomFilterEntity::class,
        ScanHistoryEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class SweepDatabase : RoomDatabase() {
    abstract fun sweepDao(): SweepDao

    companion object {
        @Volatile
        private var INSTANCE: SweepDatabase? = null

        fun getInstance(context: Context): SweepDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(context: Context): SweepDatabase {
            return Room.databaseBuilder(
                context,
                SweepDatabase::class.java,
                "sweep_maintenance.db",
            )
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        CoroutineScope(Dispatchers.IO).launch {
                            val dao = getInstance(context).sweepDao()
                            // Seed essential safety exclusions so Sweep never touches critical app/media markers
                            dao.insertExclusion(
                                ExclusionEntity(
                                    type = ExclusionType.PACKAGE.name,
                                    pattern = context.packageName,
                                    label = "Sweep (Self)",
                                ),
                            )
                            dao.insertExclusion(
                                ExclusionEntity(
                                    type = ExclusionType.REGEX.name,
                                    pattern = ".*\\.nomedia$",
                                    label = "Preserve .nomedia markers",
                                ),
                            )
                            dao.insertExclusion(
                                ExclusionEntity(
                                    type = ExclusionType.PATH.name,
                                    pattern = "/storage/emulated/0/Documents/Backups",
                                    label = "User Backups Folder",
                                ),
                            )
                        }
                    }
                })
                .build()
        }
    }
}
