package com.dreamhaus.tracking.drive

import com.dreamhaus.tracking.model.BackupV2

data class DriveRemoteInfo(
    val fileId: String,
    val fileName: String,
    val modifiedTimeMs: Long,
    val sizeBytes: Long,
    val backupTimestamp: Long? = null
)

data class DriveDownloadResult(
    val info: DriveRemoteInfo,
    val backup: BackupV2
)

data class DriveUploadResult(
    val fileId: String,
    val fileName: String,
    val uploadedTimestamp: Long,
    val overwrittenExisting: Boolean
)

data class DriveFileEntry(
    val fileId: String,
    val name: String,
    val mimeType: String,
    val modifiedTimeMs: Long,
    val sizeBytes: Long
)
