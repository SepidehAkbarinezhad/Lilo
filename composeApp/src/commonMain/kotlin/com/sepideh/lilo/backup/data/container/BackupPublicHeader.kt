package com.sepideh.lilo.backup.data.container

import com.sepideh.lilo.backup.data.container.exception.BackupContainerException

/**
 *     .lilo → public header (8 bytes)
 *     | "LILOBK" (6) | fileFormatVersion (1) | encryptionVersion (1) |
 *
 * These bytes select the decoder before decryption. Preserve them exactly as associated data.
 */
internal object BackupPublicHeader {
    // Identifies the file as a Lilo backup by its initial bytes.
    private val magic = "LILOBK".encodeToByteArray()
    private val fileFormatVersionOffset = magic.size
    private val encryptionVersionOffset = fileFormatVersionOffset + 1
    val sizeBytes = encryptionVersionOffset + 1

    /**
     * Defines the public header, encrypted feature header and entry framing. Once released,
     * these byte layouts must stay readable. Incompatible layouts need a new fileFormatVersion.
     */
    const val fileFormatVersion = 1

    /**
     * Selects the exact passphrase derivation and encrypted stream contract. The current
     * Argon2id costs are provisional pending physical-device measurements. Changing a released
     * profile would prevent deriving the same key for old files, so assign a new encryptionVersion.
     */
    const val encryptionVersion = 1

    // Builds the binary public header for the backup file.
    fun encode(): ByteArray = magic + byteArrayOf(fileFormatVersion.toByte(), encryptionVersion.toByte())

    fun validate(bytes: ByteArray) {
        if (bytes.size != sizeBytes || magic.indices.any { bytes[it] != magic[it] }) {
            throw BackupContainerException.InvalidHeader()
        }
        if (bytes[fileFormatVersionOffset] != fileFormatVersion.toByte()) {
            throw BackupContainerException.UnsupportedFileFormat()
        }
        if (bytes[encryptionVersionOffset] != encryptionVersion.toByte()) {
            throw BackupContainerException.UnsupportedEncryption()
        }
    }
}
