package com.dreamhaus.tracking.drive

import com.dreamhaus.tracking.data.AppPaths
import com.dreamhaus.tracking.data.BackupCodec
import com.dreamhaus.tracking.model.BackupV2
import com.google.api.client.extensions.java6.auth.oauth2.AuthorizationCodeInstalledApp
import com.google.api.client.extensions.jetty.auth.oauth2.LocalServerReceiver
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeFlow
import com.google.api.client.googleapis.auth.oauth2.GoogleClientSecrets
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport
import com.google.api.client.googleapis.json.GoogleJsonResponseException
import com.google.api.client.http.ByteArrayContent
import com.google.api.client.json.gson.GsonFactory
import com.google.api.client.util.store.FileDataStoreFactory
import com.google.api.services.drive.Drive
import com.google.api.services.drive.DriveScopes
import com.google.api.services.drive.model.File as DriveFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileReader

class GoogleDriveService(
    private val credentialsFile: File = AppPaths.googleCredentialsFile,
    private val tokensDir: File = AppPaths.googleTokensDir
) {
    private val jsonFactory = GsonFactory.getDefaultInstance()
    private val scopes = listOf(DriveScopes.DRIVE_FILE)

    @Volatile
    private var cachedDrive: Drive? = null

    fun hasCredentialsFile(): Boolean = credentialsFile.exists() && credentialsFile.length() > 0L

    fun hasStoredToken(): Boolean {
        val storedCredential = File(tokensDir, "StoredCredential")
        return storedCredential.exists() && storedCredential.length() > 0L
    }

    suspend fun importCredentialsFile(source: File) = withContext(Dispatchers.IO) {
        val text = source.readText(Charsets.UTF_8)
        require(text.contains("\"installed\"") && text.contains("\"client_id\"") && text.contains("\"client_secret\"")) {
            "Нужен OAuth 2.0 JSON типа Desktop app (с блоком \"installed\", client_id и client_secret) из того же проекта Google Cloud Console, что и у Android-приложения."
        }
        credentialsFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
        credentialsFile.writeText(text, Charsets.UTF_8)
        cachedDrive = null
    }

    suspend fun signIn(): String = withContext(Dispatchers.IO) {
        cachedDrive = null
        val drive = getOrCreateDrive()
        val about = drive.about().get().setFields("user(displayName,emailAddress)").execute()
        about.user?.emailAddress ?: about.user?.displayName ?: "Google Drive подключён"
    }

    suspend fun getConnectedAccountLabel(): String? = withContext(Dispatchers.IO) {
        if (!hasCredentialsFile() || !hasStoredToken()) return@withContext null
        runCatching {
            val drive = getOrCreateDrive()
            val about = drive.about().get().setFields("user(displayName,emailAddress)").execute()
            val email = about.user?.emailAddress.orEmpty()
            val name = about.user?.displayName.orEmpty()
            when {
                email.isNotBlank() && name.isNotBlank() -> "$name ($email)"
                email.isNotBlank() -> email
                name.isNotBlank() -> name
                else -> "Подключён"
            }
        }.getOrNull()
    }

    suspend fun signOut() = withContext(Dispatchers.IO) {
        cachedDrive = null
        if (tokensDir.exists()) {
            tokensDir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    suspend fun findRemoteBackup(
        knownFileId: String,
        folderName: String,
        fileName: String,
        readBackupTimestamp: Boolean = true
    ): DriveRemoteInfo? = withContext(Dispatchers.IO) {
        val drive = getOrCreateDrive()
        val found = resolveExistingFile(drive, knownFileId, folderName, fileName) ?: return@withContext null
        val backupTs = if (readBackupTimestamp) {
            runCatching {
                val content = downloadRawJson(drive, found.id)
                BackupCodec.decode(content).timestamp
            }.getOrNull()
        } else {
            null
        }
        DriveRemoteInfo(
            fileId = found.id,
            fileName = found.name ?: fileName,
            modifiedTimeMs = found.modifiedTime?.value ?: 0L,
            sizeBytes = found.getSize() ?: 0L,
            backupTimestamp = backupTs
        )
    }

    suspend fun uploadAndOverwrite(
        backup: BackupV2,
        knownFileId: String,
        folderName: String,
        fileName: String
    ): DriveUploadResult = withContext(Dispatchers.IO) {
        val drive = getOrCreateDrive()
        val safeFileName = fileName.trim().ifBlank { "dreamhaus_backup_v2.json" }
        val jsonText = BackupCodec.encode(backup)
        val content = ByteArrayContent("application/json", jsonText.toByteArray(Charsets.UTF_8))

        val existing = resolveExistingFile(drive, knownFileId, folderName, safeFileName)
        if (existing != null) {
            val meta = DriveFile().apply {
                name = safeFileName
                mimeType = "application/json"
            }
            val updated = drive.files().update(existing.id, meta, content)
                .setFields("id,name,modifiedTime")
                .execute()
            DriveUploadResult(
                fileId = updated.id,
                fileName = updated.name ?: safeFileName,
                uploadedTimestamp = backup.timestamp,
                overwrittenExisting = true
            )
        } else {
            val meta = DriveFile().apply {
                name = safeFileName
                mimeType = "application/json"
                if (folderName.isNotBlank()) {
                    val folderId = findOrCreateFolder(drive, folderName.trim())
                    parents = listOf(folderId)
                }
            }
            val created = drive.files().create(meta, content)
                .setFields("id,name,modifiedTime")
                .execute()
            DriveUploadResult(
                fileId = created.id,
                fileName = created.name ?: safeFileName,
                uploadedTimestamp = backup.timestamp,
                overwrittenExisting = false
            )
        }
    }

    suspend fun downloadBackup(
        knownFileId: String,
        folderName: String,
        fileName: String
    ): DriveDownloadResult = withContext(Dispatchers.IO) {
        val drive = getOrCreateDrive()
        val existing = resolveExistingFile(drive, knownFileId, folderName, fileName)
            ?: error("Файл «$fileName» не найден на Google Диске")
        val raw = downloadRawJson(drive, existing.id)
        val backup = BackupCodec.decode(raw)
        DriveDownloadResult(
            info = DriveRemoteInfo(
                fileId = existing.id,
                fileName = existing.name ?: fileName,
                modifiedTimeMs = existing.modifiedTime?.value ?: 0L,
                sizeBytes = existing.getSize() ?: raw.toByteArray(Charsets.UTF_8).size.toLong(),
                backupTimestamp = backup.timestamp
            ),
            backup = backup
        )
    }

    private fun getOrCreateDrive(): Drive {
        cachedDrive?.let { return it }
        require(hasCredentialsFile()) {
            "Файл credentials.json не найден. Укажите OAuth 2.0 Desktop credentials.json в настройках."
        }
        val httpTransport = GoogleNetHttpTransport.newTrustedTransport()
        val clientSecrets = FileReader(credentialsFile).use {
            GoogleClientSecrets.load(jsonFactory, it)
        }
        if (!tokensDir.exists()) tokensDir.mkdirs()

        val flow = GoogleAuthorizationCodeFlow.Builder(
            httpTransport,
            jsonFactory,
            clientSecrets,
            scopes
        )
            .setDataStoreFactory(FileDataStoreFactory(tokensDir))
            .setAccessType("offline")
            .build()

        val receiver = LocalServerReceiver.Builder()
            .setPort(-1)
            .build()

        val credential = AuthorizationCodeInstalledApp(flow, receiver).authorize("dreamhaus_desktop_user")
        return Drive.Builder(httpTransport, jsonFactory, credential)
            .setApplicationName("DreamHausWorkerTrackingDesktop")
            .build()
            .also { cachedDrive = it }
    }

    private fun resolveExistingFile(
        drive: Drive,
        knownFileId: String,
        folderName: String,
        fileName: String
    ): DriveFile? {
        if (knownFileId.isNotBlank()) {
            val byId = try {
                drive.files().get(knownFileId)
                    .setFields("id,name,modifiedTime,size,trashed")
                    .execute()
            } catch (e: GoogleJsonResponseException) {
                if (e.statusCode == 404) null else throw e
            }
            if (byId != null && byId.trashed != true) {
                return byId
            }
        }

        val escapedName = escapeQuery(fileName.trim())
        val folderId = if (folderName.isNotBlank()) findFolderId(drive, folderName.trim()) else null
        val query = buildString {
            append("name = '$escapedName' and trashed = false")
            if (folderId != null) {
                append(" and '$folderId' in parents")
            }
        }
        val list = drive.files().list()
            .setQ(query)
            .setSpaces("drive")
            .setOrderBy("modifiedTime desc")
            .setPageSize(5)
            .setFields("files(id,name,modifiedTime,size,trashed)")
            .execute()
        return list.files?.firstOrNull()
    }

    private fun findFolderId(drive: Drive, folderName: String): String? {
        val escaped = escapeQuery(folderName)
        val result = drive.files().list()
            .setQ("mimeType = 'application/vnd.google-apps.folder' and name = '$escaped' and trashed = false")
            .setSpaces("drive")
            .setPageSize(1)
            .setFields("files(id,name)")
            .execute()
        return result.files?.firstOrNull()?.id
    }

    private fun findOrCreateFolder(drive: Drive, folderName: String): String {
        findFolderId(drive, folderName)?.let { return it }
        val meta = DriveFile().apply {
            name = folderName
            mimeType = "application/vnd.google-apps.folder"
        }
        return drive.files().create(meta)
            .setFields("id")
            .execute()
            .id
    }

    private fun downloadRawJson(drive: Drive, fileId: String): String {
        val output = ByteArrayOutputStream()
        drive.files().get(fileId).executeMediaAndDownloadTo(output)
        return output.toString(Charsets.UTF_8.name())
    }

    suspend fun listFilesInFolder(folderName: String): List<DriveFileEntry> = withContext(Dispatchers.IO) {
        val drive = getOrCreateDrive()
        val folderId = if (folderName.isNotBlank()) findFolderId(drive, folderName.trim()) ?: return@withContext emptyList() else null
        val q = buildString {
            append("trashed = false")
            if (folderId != null) append(" and '$folderId' in parents")
        }
        val list = drive.files().list()
            .setQ(q)
            .setSpaces("drive")
            .setPageSize(100)
            .setFields("files(id,name,mimeType,modifiedTime,size)")
            .execute()
        list.files.orEmpty().map { f ->
            DriveFileEntry(
                fileId = f.id,
                name = f.name ?: "",
                mimeType = f.mimeType ?: "",
                modifiedTimeMs = f.modifiedTime?.value ?: 0L,
                sizeBytes = f.getSize() ?: 0L
            )
        }
    }

    suspend fun uploadOrUpdateBinaryFile(
        folderName: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): DriveFileEntry = withContext(Dispatchers.IO) {
        val drive = getOrCreateDrive()
        val safeName = fileName.trim()
        val existing = resolveExistingFile(drive, knownFileId = "", folderName = folderName, fileName = safeName)
        val content = ByteArrayContent(mimeType, bytes)
        if (existing != null) {
            val meta = DriveFile().apply {
                name = safeName
                this.mimeType = mimeType
            }
            val updated = drive.files().update(existing.id, meta, content)
                .setFields("id,name,mimeType,modifiedTime,size")
                .execute()
            DriveFileEntry(
                fileId = updated.id,
                name = updated.name ?: safeName,
                mimeType = updated.mimeType ?: mimeType,
                modifiedTimeMs = updated.modifiedTime?.value ?: System.currentTimeMillis(),
                sizeBytes = updated.getSize() ?: bytes.size.toLong()
            )
        } else {
            val meta = DriveFile().apply {
                name = safeName
                this.mimeType = mimeType
                if (folderName.isNotBlank()) {
                    parents = listOf(findOrCreateFolder(drive, folderName.trim()))
                }
            }
            val created = drive.files().create(meta, content)
                .setFields("id,name,mimeType,modifiedTime,size")
                .execute()
            DriveFileEntry(
                fileId = created.id,
                name = created.name ?: safeName,
                mimeType = created.mimeType ?: mimeType,
                modifiedTimeMs = created.modifiedTime?.value ?: System.currentTimeMillis(),
                sizeBytes = created.getSize() ?: bytes.size.toLong()
            )
        }
    }

    suspend fun downloadBinaryFile(folderName: String, fileName: String): ByteArray = withContext(Dispatchers.IO) {
        val drive = getOrCreateDrive()
        val existing = resolveExistingFile(drive, knownFileId = "", folderName = folderName, fileName = fileName)
            ?: error("Файл «$fileName» не найден в папке «$folderName» на Google Диске")
        val output = ByteArrayOutputStream()
        drive.files().get(existing.id).executeMediaAndDownloadTo(output)
        output.toByteArray()
    }

    private fun escapeQuery(value: String): String =
        value.replace("\\", "\\\\").replace("'", "\\'")
}
