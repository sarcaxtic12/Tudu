package com.hyder.tudu.data.local

import androidx.room3.useWriterConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.execSQL

/**
 * Wraps BundledSQLiteDriver so PRAGMA auto_vacuum = INCREMENTAL executes on connection open
 * BEFORE Room creates tables on a fresh database, guaranteeing incremental vacuum works
 * cleanly after nightly 95-day local eviction.
 */
class IncrementalVacuumDriver(
    private val delegate: SQLiteDriver,
) : SQLiteDriver {
    override fun open(fileName: String): SQLiteConnection {
        val connection = delegate.open(fileName)
        connection.execSQL("PRAGMA auto_vacuum = INCREMENTAL;")
        connection.execSQL("PRAGMA journal_mode = WAL;")
        connection.execSQL("PRAGMA busy_timeout = 5000;")
        return connection
    }
}

suspend fun TuduDatabase.runIncrementalVacuum(maxPages: Int = 200) {
    useWriterConnection { transactor ->
        transactor.usePrepared("PRAGMA incremental_vacuum($maxPages);") { stmt ->
            while (stmt.step()) {
                // drain pragma step
            }
        }
    }
}

suspend fun TuduDatabase.readAutoVacuumMode(): Int =
    useWriterConnection { transactor ->
        transactor.usePrepared("PRAGMA auto_vacuum;") { stmt ->
            if (stmt.step()) stmt.getInt(0) else -1
        }
    }
