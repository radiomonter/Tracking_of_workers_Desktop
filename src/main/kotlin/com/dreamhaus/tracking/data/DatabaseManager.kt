package com.dreamhaus.tracking.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.dreamhaus.tracking.db.DreamHausDatabase
import java.io.File
import java.util.Properties

class DatabaseManager(
    val dbFile: File = AppPaths.databaseFile
) {
    private val driver: JdbcSqliteDriver
    val database: DreamHausDatabase

    init {
        dbFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
        val properties = Properties().apply {
            put("foreign_keys", "false")
        }
        driver = JdbcSqliteDriver("jdbc:sqlite:${dbFile.absolutePath}", properties)

        driver.executeQuery(
            identifier = null,
            sql = "PRAGMA busy_timeout = 5000;",
            mapper = { QueryResult.Value(Unit) },
            parameters = 0
        )
        driver.executeQuery(
            identifier = null,
            sql = "PRAGMA journal_mode = WAL;",
            mapper = { QueryResult.Value(Unit) },
            parameters = 0
        )

        val hasAppSetting = driver.executeQuery(
            identifier = null,
            sql = "SELECT name FROM sqlite_master WHERE type='table' AND name='app_setting';",
            mapper = { cursor -> QueryResult.Value(cursor.next().value) },
            parameters = 0
        ).value

        if (!hasAppSetting) {
            DreamHausDatabase.Schema.create(driver)
        }

        database = DreamHausDatabase(driver)
    }

    fun close() {
        driver.close()
    }
}
