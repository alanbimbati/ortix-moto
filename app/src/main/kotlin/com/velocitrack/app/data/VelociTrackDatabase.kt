package com.velocitrack.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [SessionEntity::class, TelemetrySampleEntity::class], version = 2, exportSchema = false)
abstract class VelociTrackDatabase : RoomDatabase() {

    abstract fun sessionDao(): SessionDao

    companion object {
        @Volatile private var instance: VelociTrackDatabase? = null

        /** v2: leanAngleDeg/accelG become nullable. SQLite can't relax NOT NULL in place, so the table is rebuilt. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `telemetry_samples_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`sessionId` INTEGER NOT NULL, `timestampMs` INTEGER NOT NULL, `latitude` REAL, `longitude` REAL, " +
                        "`speedKmh` REAL NOT NULL, `leanAngleDeg` REAL, `accelG` REAL, " +
                        "FOREIGN KEY(`sessionId`) REFERENCES `sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL(
                    "INSERT INTO `telemetry_samples_new` (id, sessionId, timestampMs, latitude, longitude, speedKmh, leanAngleDeg, accelG) " +
                        "SELECT id, sessionId, timestampMs, latitude, longitude, speedKmh, " +
                        "CASE WHEN speedKmh >= 10 THEN leanAngleDeg END, CASE WHEN speedKmh >= 10 THEN accelG END FROM `telemetry_samples`"
                )
                db.execSQL("DROP TABLE `telemetry_samples`")
                db.execSQL("ALTER TABLE `telemetry_samples_new` RENAME TO `telemetry_samples`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_telemetry_samples_sessionId` ON `telemetry_samples` (`sessionId`)")
            }
        }

        fun get(context: Context): VelociTrackDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, VelociTrackDatabase::class.java, "velocitrack.db")
                .addMigrations(MIGRATION_1_2)
                .build()
                .also { instance = it }
        }
    }
}
