package com.dreamhaus.tracking.data

import java.io.File

object AppPaths {
    val appDataDir: File by lazy {
        val localAppData = System.getenv("LOCALAPPDATA")
        val base = if (!localAppData.isNullOrBlank()) {
            File(localAppData, "DreamHausWorkerTracking")
        } else {
            File(System.getProperty("user.home"), ".dreamhaus-worker-tracking")
        }
        if (!base.exists()) base.mkdirs()
        base
    }

    val databaseFile: File by lazy {
        File(appDataDir, "dreamhaus.db")
    }

    val localSnapshotsDir: File by lazy {
        File(appDataDir, "snapshots").also { if (!it.exists()) it.mkdirs() }
    }

    val googleCredentialsFile: File by lazy {
        File(appDataDir, "credentials.json")
    }

    val googleTokensDir: File by lazy {
        File(appDataDir, "google_tokens").also { if (!it.exists()) it.mkdirs() }
    }
}
