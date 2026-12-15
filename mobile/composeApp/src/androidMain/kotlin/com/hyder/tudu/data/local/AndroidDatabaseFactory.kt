package com.hyder.tudu.data.local

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver

object AndroidDatabaseFactory {
    private const val DB_NAME = "tudu_local.db"

    fun create(context: Context): TuduDatabase {
        val dbFile = context.applicationContext.getDatabasePath(DB_NAME)
        return Room.databaseBuilder<TuduDatabase>(
            context = context.applicationContext,
            name = dbFile.absolutePath,
        )
            .setDriver(IncrementalVacuumDriver(BundledSQLiteDriver()))
            .build()
    }
}
