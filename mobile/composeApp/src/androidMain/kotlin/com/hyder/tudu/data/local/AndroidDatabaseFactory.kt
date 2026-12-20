package com.hyder.tudu.data.local

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver

/**
 * Process-wide Room 3 singleton so Activity UI, WorkManager workers, and BroadcastReceivers
 * share one Room InvalidationTracker and reactive Flow updates propagate reliably.
 */
object AndroidDatabaseFactory {
    private const val DB_NAME = "tudu_local.db"

    @Volatile
    private var instance: TuduDatabase? = null

    fun getInstance(context: Context): TuduDatabase {
        return instance ?: synchronized(this) {
            instance ?: buildDatabase(context.applicationContext).also { instance = it }
        }
    }

    fun create(context: Context): TuduDatabase = getInstance(context)

    private fun buildDatabase(appContext: Context): TuduDatabase {
        val dbFile = appContext.getDatabasePath(DB_NAME)
        dbFile.parentFile?.mkdirs()
        return Room.databaseBuilder<TuduDatabase>(
            context = appContext,
            name = dbFile.absolutePath,
        )
            .addMigrations(TUDU_MIGRATION_1_2, TUDU_MIGRATION_2_3)
            .setDriver(IncrementalVacuumDriver(BundledSQLiteDriver()))
            .build()
    }
}
