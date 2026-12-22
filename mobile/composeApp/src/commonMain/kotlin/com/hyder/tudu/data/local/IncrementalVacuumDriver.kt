package com.hyder.tudu.data.local

import androidx.room3.useWriterConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_CREATE
import androidx.sqlite.driver.bundled.SQLITE_OPEN_FULLMUTEX
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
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
        val connection = if (delegate is BundledSQLiteDriver) {
            delegate.open(
                fileName = fileName,
                flags = SQLITE_OPEN_READWRITE or SQLITE_OPEN_CREATE or SQLITE_OPEN_FULLMUTEX,
            )
        } else {
            delegate.open(fileName)
        }
        connection.execSQL("PRAGMA busy_timeout = 10000;")
        runPragmaWithRetry {
            val currentAutoVacuum = connection.prepare("PRAGMA auto_vacuum;").use { stmt ->
                if (stmt.step()) stmt.getInt(0) else -1
            }
            if (currentAutoVacuum != 2) {
                connection.execSQL("PRAGMA auto_vacuum = INCREMENTAL;")
            }
        }
        runPragmaWithRetry {
            val currentJournalMode = connection.prepare("PRAGMA journal_mode;").use { stmt ->
                if (stmt.step()) stmt.getText(0) else ""
            }
            if (!currentJournalMode.equals("wal", ignoreCase = true)) {
                connection.execSQL("PRAGMA journal_mode = WAL;")
            }
        }
        return connection
    }

    private fun runPragmaWithRetry(maxAttempts: Int = 8, block: () -> Unit) {
        var attempt = 0
        while (attempt < maxAttempts) {
            val result = runCatching(block)
            if (result.isSuccess) return
            val msg = result.exceptionOrNull()?.message.orEmpty()
            val isBusy = msg.contains("locked", ignoreCase = true) ||
                msg.contains("busy", ignoreCase = true) ||
                msg.contains("code: 5", ignoreCase = true)
            if (!isBusy || attempt == maxAttempts - 1) {
                // If another connection already initialized WAL/auto_vacuum while racing, do not fail open()
                if (isBusy) return
                throw result.exceptionOrNull()!!
            }
            attempt += 1
        }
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
