package com.dreamhaus.tracking

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.dreamhaus.tracking.data.AppPaths
import com.dreamhaus.tracking.data.DatabaseManager
import com.dreamhaus.tracking.data.TrackingRepository
import com.dreamhaus.tracking.drive.GoogleDriveService
import com.dreamhaus.tracking.ui.AppState
import com.dreamhaus.tracking.ui.DreamHausTheme
import com.dreamhaus.tracking.ui.MainWindowContent
import javax.imageio.ImageIO

fun main() {
    val sqliteTmp = AppPaths.appDataDir.resolve("sqlite-tmp").also { it.mkdirs() }
    System.setProperty("org.sqlite.tmpdir", sqliteTmp.absolutePath)

    val databaseManager = DatabaseManager()
    val repository = TrackingRepository(databaseManager.database)
    val driveService = GoogleDriveService()

    application {
        val scope = rememberCoroutineScope()
        val appState = remember { AppState(repository, driveService, scope) }
        val appIcon = remember {
            val stream = Thread.currentThread().contextClassLoader?.getResourceAsStream("dreamhaus_icon.png")
            stream?.use { BitmapPainter(ImageIO.read(it).toComposeImageBitmap()) }
        }

        LaunchedEffect(Unit) {
            appState.initialize()
        }

        Window(
            onCloseRequest = {
                databaseManager.close()
                exitApplication()
            },
            title = "${appState.settings.companyName.ifBlank { "DreamHaus" }} — Учёт рабочих",
            icon = appIcon,
            state = rememberWindowState(width = 1320.dp, height = 820.dp)
        ) {
            DreamHausTheme {
                MainWindowContent(appState)
            }
        }
    }
}
