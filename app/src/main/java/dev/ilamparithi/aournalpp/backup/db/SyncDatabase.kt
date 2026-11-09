package dev.ilamparithi.aournalpp.backup.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [SyncMetadataEntity::class],
    version = 4,
    exportSchema = false
)
abstract class SyncDatabase : RoomDatabase() {

    abstract fun syncMetadataDao(): SyncMetadataDao

    companion object {
        @Volatile
        private var INSTANCE: SyncDatabase? = null

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sync_metadata ADD COLUMN deviceId TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sync_metadata_new` (
                        `serviceId` TEXT NOT NULL,
                        `relativePath` TEXT NOT NULL,
                        `scope` TEXT NOT NULL,
                        `localSha256` TEXT,
                        `remoteHash` TEXT,
                        `localLastModified` INTEGER NOT NULL,
                        `remoteLastModified` INTEGER NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `lastSyncedAt` INTEGER NOT NULL,
                        `deviceId` TEXT NOT NULL,
                        `isDeletedLocally` INTEGER NOT NULL,
                        `isDeletedRemotely` INTEGER NOT NULL,
                        `tombstoneEpochMs` INTEGER NOT NULL,
                        `syncStatus` TEXT NOT NULL,
                        PRIMARY KEY(`serviceId`, `scope`, `relativePath`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    INSERT INTO `sync_metadata_new` (
                        `serviceId`, `relativePath`, `scope`, `localSha256`, `remoteHash`,
                        `localLastModified`, `remoteLastModified`, `sizeBytes`, `lastSyncedAt`,
                        `deviceId`, `isDeletedLocally`, `isDeletedRemotely`, `tombstoneEpochMs`, `syncStatus`
                    )
                    SELECT
                        `serviceId`, `relativePath`, `scope`, `localSha256`, `remoteHash`,
                        `localLastModified`, 0, `sizeBytes`, `lastSyncedAt`,
                        `deviceId`, 0, 0, 0, 'IN_SYNC'
                    FROM `sync_metadata`
                    """.trimIndent()
                )

                db.execSQL("DROP TABLE `sync_metadata`")
                db.execSQL("ALTER TABLE `sync_metadata_new` RENAME TO `sync_metadata`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `idx_sync_metadata_service_scope` ON `sync_metadata` (`serviceId`, `scope`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `idx_sync_metadata_tombstone` ON `sync_metadata` (`serviceId`, `isDeletedLocally`, `isDeletedRemotely`)")
            }
        }

        fun getInstance(context: Context): SyncDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    SyncDatabase::class.java,
                    "aournal_sync_metadata.db"
                ).addMigrations(MIGRATION_2_3, MIGRATION_3_4)
                .enableMultiInstanceInvalidation()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
