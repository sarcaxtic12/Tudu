package com.hyder.tudu.data.local

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import platform.Foundation.NSHomeDirectory

/**
 * Compilable iOS Room 3 database factory stub using BundledSQLiteDriver + IncrementalVacuumDriver.
 */
object IosDatabaseFactory {
    fun create(fileName: String = "tudu_local.db"): TuduDatabase {
        val dbFilePath = "${NSHomeDirectory()}/Documents/$fileName"
        return Room.databaseBuilder<TuduDatabase>(name = dbFilePath)
            .addMigrations(TUDU_MIGRATION_1_2, TUDU_MIGRATION_2_3)
            .setDriver(IncrementalVacuumDriver(BundledSQLiteDriver()))
            .build()
    }
}
