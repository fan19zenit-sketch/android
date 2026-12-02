package com.example.simplephotouploader

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [PhotoRecordEntity::class, LabPurchaseDraftEntity::class],
    version = 8,
    exportSchema = false,
)
abstract class PilotDatabase : RoomDatabase() {
    abstract fun photoRecordDao(): PhotoRecordDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE photo_records ADD COLUMN manualRetryApproved INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE photo_records ADD COLUMN photoContext TEXT")
            }
        }
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE photo_records ADD COLUMN photoContextAck TEXT")
            }
        }
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE photo_records ADD COLUMN captureDeviceUuid TEXT")
                db.execSQL("ALTER TABLE photo_records ADD COLUMN captureBackendUrl TEXT")
            }
        }
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE photo_records ADD COLUMN reportData TEXT")
                db.execSQL("ALTER TABLE photo_records ADD COLUMN reportDraft TEXT")
                db.execSQL("ALTER TABLE photo_records ADD COLUMN cleaningSession TEXT")
                db.execSQL("ALTER TABLE photo_records ADD COLUMN cleaningStep INTEGER")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE photo_records ADD COLUMN purchaseId TEXT")
                db.execSQL("ALTER TABLE photo_records ADD COLUMN purchaseIndex INTEGER")
                db.execSQL("ALTER TABLE photo_records ADD COLUMN purchaseWeighed INTEGER")
                db.execSQL("CREATE UNIQUE INDEX index_photo_records_purchaseId_purchaseIndex ON photo_records(purchaseId, purchaseIndex)")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS lab_purchase_draft (
                    shiftKey TEXT NOT NULL PRIMARY KEY, id TEXT NOT NULL, responsibleId TEXT NOT NULL,
                    responsibleName TEXT NOT NULL, itemCount INTEGER NOT NULL, goods TEXT NOT NULL, amount TEXT NOT NULL)""")
            }
        }

        @Volatile
        private var instance: PilotDatabase? = null

        fun get(context: Context): PilotDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PilotDatabase::class.java,
                    "pilot-photo-db"
                )
                    .addMigrations(
                        MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
                        MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8,
                    )
                    .allowMainThreadQueries()
                    .build()
                    .also { instance = it }
            }
        }
    }
}
