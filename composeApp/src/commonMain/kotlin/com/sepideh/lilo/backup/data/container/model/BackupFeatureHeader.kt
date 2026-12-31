package com.sepideh.lilo.backup.data.container.model

/** Encrypted metadata for the single feature carried by a backup. */
internal data class BackupFeatureHeader(val format: BackupFeatureFormat, val createdAtEpochMillis: Long)

/**
 * Stable feature identifiers stored in backup files.
 * IDs 2 and 3 are reserved for Notes and Tasks.
 */
internal enum class BackupFeature(val id: Int) {
    Passwords(1),
}

/**
 * [featureDataModelVersion] defines entry types and their meaning
 * for one feature, independently of Room and the file layout.
 * Keep each released (feature ID, model version) pair immutable
 * so newer apps can decode its original records.
 */
internal enum class BackupFeatureFormat(
    val feature: BackupFeature,
    val featureDataModelVersion: Int,
) {
    PasswordsV1(BackupFeature.Passwords, 1),
}